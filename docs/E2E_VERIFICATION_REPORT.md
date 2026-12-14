# CardDemo End-to-End Verification Report (`s5.4` / `UNT7-23`)

> **Repository**: `sartan83/aws-mainframe-modernization-carddemo`
> **Verified `main` SHA**: `4d660a9` (2026-12-14 UTC)
> **Scope**: `full-all-modules` (Core Online + Core Batch + ASM + Optional IMS/DB2/MQ Extensions)
> **Architecture**: Java 21 / Spring Boot 3.4.5 modular monolith (`modern/`), PostgreSQL 16 + Flyway, REST + Thymeleaf/HTMX, local Docker Compose deployment

**Executive Verdict**: **The live end-to-end demo and local/CI Java test suites passed on fresh EBCDIC data. The full pilot commitment gate remains open** due to six unresolved CodeQL `security-extended` warnings on `main` (`Modern Security CI` run `49415662391`), partial live GnuCOBOL golden-master coverage for four remaining utility/migration programs (`CBACT02C`, `CBACT03C`, `CBCUS01C`, `CBEXPORT`/`CBIMPORT`), a ×10 (rather than ×1000) full-cycle k6 batch measurement, and the absence of measured manual baseline hours.

---

## 1. Live End-to-End Demo Verification on Fresh Data

Verified on `main` (`4d660a9`) via `docker compose up -d --build` (Java `21.0.13.1`, PostgreSQL `16.16`, Chrome on `http://localhost:8080`). Startup logs confirmed:
- Flyway applied 2 migrations (`v1 - init schema`, `v2 - carddemo schema`) in `64 ms`.
- `CardDemoLoaderRunner` loaded `format=EBCDIC`, `totalRows=859`, `skippedPlaceholders=1` (`DALYTRAN.PS.INIT`), `sumCurrBal=$12,269.00`, `sumTranAmt=$104,801.54`, SHA-256 checksum `033ea208d2c1dfd1415153c837928ba23d8d92e15ca51843229f6570ceef3925`.
- `/actuator/health` returned `{"status":"UP","components":{"db":{"status":"UP",...}}}`.

| Flow | CICS / Batch IDs | Verified Result |
| :--- | :--- | :--- |
| **Sign-on & User Menu** | `COSGN00` → `COMEN01` | Authenticated as `USER0001` / `PASSWORD` with database-backed session. |
| **Accounts** | `CAVW` (`COACTVW`), `CAUP` (`COACTUP`) | Displayed account `00000000001` (`$2,020.00` credit limit, `$194.00` balance) and loaded editable customer/account fields. (Write persistence verified by `CardDemoFullE2eTest`.) |
| **Credit Cards** | `CCLI`, `CCDL`, `CCUP` | Listed linked card ending `3697`, displayed cardholder/status/expiry, and loaded editable card update form. (Write persistence verified by `CardDemoFullE2eTest`.) |
| **Transactions** | `CT00`, `CT01`, `CT02` | Matched seeded `$504.77` transaction detail; added `$42.50` purchase on account `00000000002` with exact confirmation **`"Transaction added successfully"`** (ID `0000000996722788`). |
| **Bill Payment** | `CB00` (`COBIL00`) | Confirmed full `$194.00` payment (`Y`) on `00000000001`; returned **`"Payment successful"`** (ID `0000000996722789`); fresh lookup confirmed `$0.00` balance and nothing to pay. |
| **Optional Extensions** | `COPAU00`, `COPAU01`, `COTRTLI` | Feature flag ON: `COPAU00` displayed 6 approved authorizations and `COPAU01` matched selected `$1.24` Amazon.com approval; fresh session without selected account prompted cleanly (no 500 error); `COTRTLI` displayed 7 transaction types as admin. Feature flag OFF (`CARDDEMO_PENDING_AUTH_INSTALLED=false`): isolated instance displayed `"This option Pending Authorization View is not installed..."`. |
| **Admin User CRUD** | `COADM01`, `COUSR00`–`COUSR03` | Signed in as `ADMIN001` / `PASSWORD`; listed seeded users; created `DEMO0023` (`COUSR01`), updated surname to `VERIFIED` (`COUSR02`), verified persisted surname (`COUSR03`), deleted user, and confirmed absence. (Minor cosmetic note: `COUSR01` rendered with default browser styling while fully functional.) |
| **Nightly Batch Cycle** | `POST /api/batch/full-cycle` | HTTP 200 with all 6 jobs `COMPLETED` in exact JCL DAG order: `TRANBKP` → `COMBTRAN` → `POSTTRAN` → `INTCALC` → `CREASTMT` → `TRANREPT`. |

**Batch Output Verification**:
- Initial run (`G0001V00`, `518 ms`): all 6 jobs `COMPLETED`; single input record rejected with code `0103` because its date fell after the seeded account expiry.
- Follow-up run (`G0002V00`, `371 ms`, run ID `6d8ca877-35cf-4541-bae3-3ee793196a39`): 2 daily records processed — 1 posted (`$12.50`, ID `9999002300000002`) and 1 expired control rejected (`0103`).
- Verified non-empty generated artifacts under `/var/carddemo/gdg/unt7-23`:
  - Plain-text statement: `109,593` bytes (contains posted ID `9999002300000002` and `$12.50`)
  - HTML statement: `770,933` bytes
  - PDF statement: `133,491` bytes (valid `%PDF-` header)
  - Daily transaction report (`DALYREPT`): `28,462` bytes (contains posted ID `9999002300000002` and `$12.50`)

> **Demo Video & Screenshots**: The recorded end-to-end demo video (`1m 28s`) and key verification screenshots (`CT02` transaction confirmation, `CB00` bill payment + zero-balance recheck, and 6-job batch completion) are attached to the `s5.4` PR and linked on the session's chaptered recording viewer.

---

## 2. Exact Test Counts (Local & Hosted CI)

### 2.1 Maven Reactor Breakdown (`mvn -f modern/pom.xml -B test` on `4d660a9`)

| Module | Tests Run | Failures | Errors | Skipped |
| :--- | ---: | ---: | ---: | ---: |
| `carddemo-common` | 22 | 0 | 0 | 0 |
| `carddemo-data` | 11 | 0 | 0 | 0 |
| `carddemo-online-auth` | 66 | 0 | 0 | 0 |
| `carddemo-online-users` | 31 | 0 | 0 | 0 |
| `carddemo-online-accounts` | 25 | 0 | 0 | 0 |
| `carddemo-online-cards` | 31 | 0 | 0 | 0 |
| `carddemo-online-transactions` | 37 | 0 | 0 | 0 |
| `carddemo-online-billpay` | 27 | 0 | 0 | 0 |
| `carddemo-online-extensions` | 22 | 0 | 0 | 0 |
| `carddemo-batch-posting` | 8 | 0 | 0 | 0 |
| `carddemo-batch-statements` | 10 | 0 | 0 | 0 |
| `carddemo-batch-readers` | 9 | 0 | 0 | 0 |
| `carddemo-batch-migration` | 18 | 0 | 0 | 0 |
| `carddemo-batch-orchestrator` | 14 | 0 | 0 | 0 |
| `carddemo-loader` | 7 | 0 | 0 | 0 |
| `carddemo-app` | 6 | 0 | 0 | 0 |
| `carddemo-parity-tests` | 15 | 0 | 0 | 0 |
| `carddemo-e2e` | 9 | 0 | 0 | 0 |
| **Reactor Total (18 test modules)** | **368** | **0** | **0** | **0** |

### 2.2 Standalone & Companion Verification Suites

| Suite / Command | Passed | Failures / Errors | Skipped | Notes |
| :--- | ---: | ---: | ---: | :--- |
| Security Hardening (`mvn -f modern/security/pom.xml -B test`) | 13 | 0 / 0 | 0 | `AuthSessionHardeningTest` (7), `SqlParameterizationHardeningTest` (6) |
| Python Golden Harness (`python3 -m unittest discover -s tools/golden -v`) | 7 | 0 / 0 | 0 | GnuCOBOL compilation, zoned-decimal comparator, `CBSTM03A`/`CUSTREC.cpy` patches |
| Python Perf Generator (`python3 -m unittest discover -s modern/perf/tests -v`) | 4 | 0 / 0 | 0 | Determinism, ×1000 counts & FK integrity, 350-byte `dailytran.txt` layout |
| **Total Local Automated Tests (all suites)** | **392** | **0 / 0** | **0** | `368` reactor + `13` security + `7` golden Python + `4` perf Python |
| Hosted GitHub Actions (`Modern Java 21 CI`, [run 49415662337](https://github.com/sartan83/aws-mainframe-modernization-carddemo/actions/runs/49415662337)) | 364 | 0 / 0 | 4 | 4 skips are GnuCOBOL (`cobc`/`faketime`) golden-parity tests when `cobc` is not installed on the default GitHub runner |

---

## 3. Golden-Master Parity Results & Exceptions

Full methodology and per-exception verification live in [`docs/PARITY_EXCEPTIONS.md`](PARITY_EXCEPTIONS.md) ([PR #25](https://github.com/sartan83/aws-mainframe-modernization-carddemo/pull/25)). Both GnuCOBOL (`cobc -std=ibm -fsign=EBCDIC` under `faketime "2022-07-19 12:00:00"`) and Java (`CardDemoClock.fixed(2022-07-19T12:00:00, UTC)`) ran against PostgreSQL 16 loaded with `app/data/ASCII/`.

### 3.1 Live Golden-Master Comparison Summary

| Job / Program | Golden-Master Parity Result |
| :--- | :--- |
| **POSTTRAN (`CBTRN02C`)** | 300 processed, 262 posted, 38 rejected, RC=4. Zero diffs across `DALYREJS`, `TRANFILE`, `ACCTFILE`, and `TCATBALF` after documented normalization. |
| **INTCALC (`CBACT04C`)** | 100 category balances read, 50 accounts updated, 50 interest postings: 22 exact cent matches, 28 Java amounts `+$0.01` above COBOL truncation (aggregate difference `+$0.28`, max diff `$0.01`; see `PE-005`). |
| **CREASTMT (`CBSTM03A`/`B`)** | Byte-for-byte 80-col plain-text and 100-col HTML parity across all 50 cards and 312 transactions; separately verified enlarged collection limits (55 cards, 15 txns on one card; `PE-001`). |
| **TRANREPT (`CBTRN03C`)** | Byte-for-byte 133-col report parity across all 312 transactions. |
| **READACCT (`CBACT01C`)** | 50 records; exact `OUTFILE` (`50×107 B`) and `ARRYFILE` (`50×110 B`) lengths with numeric-by-value parity. |
| **Online Business Rules** | `OnlineBusinessRulesParityTest` verified `COSGN00C`, `COMEN01C`, `COADM01C`, `COUSR01C`, `COACTVWC`, `COTRN02C`, `COBIL00C`, `COPAUA0C`, `COTRTLIC`, `CODATE01` against legacy validation order, messages, and RBAC (unit/service rule parity, not a live CICS region). |

**Coverage Limits**:
- `TRANBKP` and `COMBTRAN` completed in exact JCL order inside the full batch DAG; job status alone is not an independent byte-for-byte golden comparison.
- Live GnuCOBOL golden-master comparisons were not established for `CBACT02C`, `CBACT03C`, `CBCUS01C`, or `CBEXPORT`/`CBIMPORT` (these are covered by unit/integration tests in `carddemo-batch-readers` and `carddemo-batch-migration`).

### 3.2 Documented Parity Exceptions (`PE-001`–`PE-009`)

| ID | Component | Summary of Intentional Divergence |
| :--- | :--- | :--- |
| **PE-001** | `CREASTMT` (`CBSTM03A`) | Removes COBOL `OCCURS 51` card and `OCCURS 10` transaction-per-card array ceilings using dynamic Java collections. |
| **PE-002** | `COMEN01C`, `COADM01C` | `MenuOptionParser` strictly rejects signed (`+1`, `-1`), `>2`-char (`101`), or non-numeric menu inputs instead of COBOL left-truncation. |
| **PE-003** | `POSTTRAN`, `INTCALC`, `READACCT` | Persists monetary amounts as PostgreSQL `NUMERIC` / `BigDecimal`; parity compares zoned-decimal overpunch values numerically. |
| **PE-004** | `CREASTMT` (`MVS-SUB`) | Omits z/OS PSA/TCB/TIOT control-block walk (stubbed in Linux GnuCOBOL harness); no effect on business statements. |
| **PE-005** | `INTCALC` (`CBACT04C`) | Uses `RoundingMode.HALF_UP` instead of COBOL cent truncation (`RoundingMode.DOWN`), yielding `+$0.01` on 28/50 accounts (`+$0.28` total). **Business sign-off required** if strict COBOL truncation is needed for parallel-run cent-exact reconciliation. |
| **PE-006** | `DALYTRAN.PS.INIT` | Ignores VSAM `LOW-VALUES` placeholder record instead of seeding a dummy row. |
| **PE-007** | `INTCALC` (`1400-COMPUTE-FEES`) | Preserves legacy no-op fee stub without fabricating fees. |
| **PE-008** | `CBEXPORT`, `CBIMPORT` | Replaces binary KSDS indexed keys with relational PostgreSQL export/import; harness strips `CUSTREC.cpy` tabs in temp build dir only. |
| **PE-009** | `POSTTRAN` (`CBTRN02C`) | Compares 19-byte `YYYY-MM-DD-HH.MM.SS` timestamp prefix byte-for-byte; ignores sub-second `faketime` jitter. |

---

## 4. k6 Performance Baseline (`s5.2`)

Baseline measurements come from [PR #24](https://github.com/sartan83/aws-mainframe-modernization-carddemo/pull/24) (`modern/perf/`, seeded `--scale 1000 --seed 20261214` against PostgreSQL 16 + `carddemo-app`). These are historical baseline measurements from PR #24 rather than a fresh re-benchmark on `4d660a9`.

- **Synthetic ×1000 Dataset**: `580,086` total rows (`50,000` each for `custdat`/`acctdat`/`carddat`/`cardxref`/`tcatbalf`, `300,000` `transact`, `10,000` `pending_auth_summary`, `20,000` `pending_auth_detail`, plus reference tables). Generation: `5.16 s`; PostgreSQL `\copy` load + `ANALYZE`: `8.03 s`.

| Workload | Scale / Config | Measured Result | Correctness Guards |
| :--- | :--- | :--- | :--- |
| **Online Mix** (`online-baseline.js`) | ×1000 DB, 10 VUs, 10 s | **6,951 reqs** (`688.77 req/s`), **p95 = 32.91 ms**, **p99 = 53.31 ms**, `0.000%` HTTP failure | `noCookiesReset: true`, `0` session bounces (`nextScreen != COSGN00`), 100% checks passed |
| **Batch `posttranJob`** (`batch-baseline.js`) | ×1000 DB, 500 daily records | **531.0 ms** (`941.6 records/sec`) | 100% checks passed |
| **Full 6-Step `fullBatchCycle`** | ×10 DB, 500 daily records | **2,084.0 ms** (`239.9 records/sec`), all 6 jobs `COMPLETED` | 100% checks passed |

**Scope Limits**: Establishes a repeatable local baseline, not a production SLA. A full 6-job cycle benchmark at ×1000 scale and a rerun on final `main` SHA remain follow-up work if production sizing is required.

---

## 5. Security Scan Status (`s5.3`)

Workflow: `.github/workflows/modern-security.yml` ([PR #23](https://github.com/sartan83/aws-mainframe-modernization-carddemo/pull/23), follow-up fix [PR #27](https://github.com/sartan83/aws-mainframe-modernization-carddemo/pull/27)). Latest `main` run at `4d660a9`: [Modern Security CI #49415662391](https://github.com/sartan83/aws-mainframe-modernization-carddemo/actions/runs/49415662391).

| Security Gate | Status on `main` (`4d660a9`) | Details |
| :--- | :--- | :--- |
| **Auth/Session & SQL Hardening** | **PASS** | `13/13` JUnit 5 checks passed (`AuthSessionHardeningTest`, `SqlParameterizationHardeningTest`) + `filter-sarif.py` self-test passed. |
| **OWASP Dependency-Check (CVSS ≥ 7)** | **PASS** | Reactor aggregate passed with pinned suppressions in `modern/security/dependency-check-suppressions.xml` (3 false positives + Spring Boot `3.4.5` BOM accepted-risk baseline expiring `2027-06-30Z`). |
| **CodeQL Java SAST (`security-extended`)** | **FAIL (6 open warnings)** | 3 documented suppressions stripped cleanly (`modern/security/codeql-suppressions.json`). **6 unsuppressed warnings remain** on `main` and block the green security gate: |

Open CodeQL warnings from run `49415662391` (static analysis warnings, not independently reproduced exploits):
1. `java/path-injection` — `modern/carddemo-batch-orchestrator/src/main/java/com/carddemo/batch/orchestrator/gdg/GdgArchiveManager.java:56`
2. `java/path-injection` — `modern/carddemo-batch-orchestrator/src/main/java/com/carddemo/batch/orchestrator/gdg/GdgArchiveManager.java:66`
3. `java/tainted-arithmetic` — `modern/carddemo-online-cards/src/main/java/com/carddemo/online/cards/service/CardListService.java:222`
4. `java/tainted-arithmetic` — `modern/carddemo-online-transactions/src/main/java/com/carddemo/online/transactions/service/TransactionListService.java:157`
5. `java/user-controlled-bypass` — `modern/carddemo-online-extensions/src/main/java/com/carddemo/online/extensions/auth/AuthFraudService.java:129`
6. `java/user-controlled-bypass` — `modern/carddemo-online-extensions/src/main/java/com/carddemo/online/extensions/auth/PendingAuthQueryService.java:144`

**Action Required**: Triage/remediate these 6 warnings (or document justified false positives in `codeql-suppressions.json`) and confirm a green `Modern Security CI` run on `main` before closing the pilot security gate.

---

## 6. Manual-vs-AI Implementation Time & Pilot Commitment Sign-Off

### 6.1 Effort & Timeline Summary (vs. `docs/MIGRATION_INVENTORY.md` §7)

| Phase | Plan Steps | Traditional Manual Estimate (`MIGRATION_INVENTORY.md` §7) | Planned AI Parallel Effort | Observed Git Wall-Clock Window (2026-12-14 UTC) | Merged PRs |
| :--- | :--- | ---: | ---: | :--- | :--- |
| **P1 — Discovery & Shared Foundation** | `s1.1`–`s1.4` | 18 eng-days | 6–8 agent-hrs | `20:35` → `21:05` (~30 min) | `#4`, `#5`, `#6`, `#7` |
| **P2 — Online CICS & Extensions** | `s2.1`–`s2.7` | 65 eng-days | 18–24 agent-hrs | `21:18` → `21:40` (~22 min, parallel) | `#9`–`#11`, `#14`, `#17`, `#19`, `#20` |
| **P3 — Batch Jobs, Utilities & Schedulers** | `s3.1`–`s3.5` | 45 eng-days | 14–18 agent-hrs | `21:19` → `21:41` (~22 min, parallel) | `#12`, `#13`, `#15`, `#16`, `#18` |
| **P4 — Data Loader, Assembly & Golden Parity** | `s4.1`–`s4.3` | 22 eng-days | 8–10 agent-hrs | `21:17` → `22:22` (~65 min, incl. `#21`) | `#8`, `#21`, `#22`, `#25` |
| **P5 — E2E, k6 Perf, Security CI & Demo** | `s5.1`–`s5.4` | 20 eng-days | 8–10 agent-hrs | `22:11` → `23:05` (+ `s5.4` demo/report) | `#23`, `#24`, `#26`, `#27`, `s5.4` PR |
| **Total (Full All Modules)** | **23 steps** | **170 eng-days (~8.5 eng-months)** | **54–70 agent-hrs (~3 calendar days)** | **2 h 30 m elapsed** (`8ec1be3` → `4d660a9`) + `s5.4` wrap-up | **24 PRs merged** + `s5.4` PR |

> **Measurement Note**: The `170 eng-days` figure is a planning estimate from `docs/MIGRATION_INVENTORY.md` §7, not a measured manual control run. The `2 h 30 m` git window (`20:35:24Z` to `23:05:24Z` on 2026-12-14) measures elapsed calendar time across parallel Devin worker sessions from inventory commit to E2E merge; it excludes pre-commit scoping, human review time, and this `s5.4` demo/report session, and is not a total agent-hours or cost ledger.

### 6.2 Pilot Commitment Criteria Assessment

| # | Commitment Criterion (`MIGRATION_INVENTORY.md` §7.2) | Status | Evidence & Open Items |
| :---: | :--- | :--- | :--- |
| 1 | **Inventory Completeness** (329 repo files mapped 1-to-1) | **Met (per `s1.1`)** | `docs/MIGRATION_INVENTORY.md` maps all 329 files (44 COBOL, 2 ASM, 21 BMS, 41 CPY, 61 JCL/PROC); `UNUSED1Y.cpy` explicitly documented as unreferenced. |
| 2 | **Build & CI Gate** (merge commits only, green `modern-ci.yml`, full tests) | **Met (with 4 hosted GnuCOBOL skips)** | `368/368` local reactor tests pass (`0` skips); hosted `Modern Java 21 CI` green (`364` pass, `4` GnuCOBOL skips). |
| 3 | **Behavioral Parity** (GnuCOBOL goldens + numbered PEs) | **Partial** | `CBTRN02C`, `CBTRN03C`, `CBACT04C`, `CBSTM03A/B`, `CBACT01C` verified live with `PE-001`–`PE-009` (`PE-005` `+$0.01` rounding needs business sign-off if cent-exact). Live goldens for `CBACT02C`, `CBACT03C`, `CBCUS01C`, `CBEXPORT`/`CBIMPORT` not established. |
| 4 | **E2E & Non-Functional Proof** (fresh load, video, k6, green security CI) | **Open (Security CI)** | Fresh EBCDIC load + live demo video passed; k6 baseline exists (×1000 online/POSTTRAN, ×10 full cycle); **CodeQL failed on `main` with 6 warnings**. |

---

## 7. Target Deployment Instructions & Verification (`local-docker-compose`)

### 7.1 Prerequisites
- Docker Engine + Docker Compose v2+ (`docker compose version`)
- Ports `8080` (CardDemo web/REST app) and `5432` (PostgreSQL 16) available (override with `CARDDEMO_PORT` and `POSTGRES_PORT`)
- Optional for local builds/tests without Docker: JDK 21, Maven 3.9+, Python 3.10+, and `gnucobol` (`cobc`) + `faketime` for live GnuCOBOL parity tests

### 7.2 Deploy & Verify via Docker Compose (Verified Target Path)

```bash
# 1. Build and start PostgreSQL 16 + carddemo-app (loads fresh EBCDIC sample data automatically)
docker compose up -d --build

# 2. Verify container status and Spring Boot health endpoint
docker compose ps
curl -sS http://localhost:8080/actuator/health
# Expected: {"status":"UP","components":{"db":{"status":"UP",...}}}

# 3. Verify fresh EBCDIC data load in startup logs
docker compose logs carddemo-app | grep "CardDemo data load completed"
# Expected: format=EBCDIC, totalRows=859, skippedPlaceholders=1, sumCurrBal=12269.00, sumTranAmt=104801.54

# 4. Open Web UI in browser
#    URL: http://localhost:8080/
#    Regular User: USER0001 / PASSWORD
#    Admin User:   ADMIN001 / PASSWORD

# 5. Trigger full 6-job nightly batch cycle via REST API
curl -sS -X POST http://localhost:8080/api/batch/full-cycle | python3 -m json.tool

# 6. Reset to a completely fresh database and GDG archive
docker compose down -v && docker compose up -d
```

### 7.3 Key Configuration Environment Variables (`docker-compose.yml`)

| Variable | Default | Purpose |
| :--- | :--- | :--- |
| `CARDDEMO_PORT` | `8080` | Host port mapped to `carddemo-app:8080` |
| `POSTGRES_PORT` | `5432` | Host port mapped to `postgres:5432` |
| `POSTGRES_DB` / `POSTGRES_USER` / `POSTGRES_PASSWORD` | `carddemo` / `carddemo` / `carddemo` | PostgreSQL connection credentials |
| `CARDDEMO_LOADER_ENABLED` | `true` | Auto-load sample datasets on startup when tables are empty |
| `CARDDEMO_LOADER_FORMAT` | `EBCDIC` | Sample dataset format (`EBCDIC` or `ASCII`) |
| `CARDDEMO_LOADER_CLEAN_BEFORE_LOAD` | `false` | Set `true` to truncate and reload on every restart |
| `CARDDEMO_PENDING_AUTH_INSTALLED` | `true` | Feature flag for optional IMS/DB2/MQ Pending Authorization screens (`COPAU00`/`01`) |
| `CARDDEMO_BATCH_GDG_BASE_DIR` | `/var/carddemo/gdg` | Persistent volume path for GDG generations, statements (TXT/HTML/PDF), and reports |

### 7.4 Standalone Fat-JAR Execution (Alternative)

```bash
# Build executable Spring Boot JAR
mvn -f modern/pom.xml -pl carddemo-app -am -DskipTests -B package

# Run against an existing PostgreSQL 16 instance
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/carddemo \
SPRING_DATASOURCE_USERNAME=carddemo \
SPRING_DATASOURCE_PASSWORD=carddemo \
CARDDEMO_LOADER_REPO_ROOT="$(pwd)" \
java -jar modern/carddemo-app/target/carddemo-app-0.1.0-SNAPSHOT-exec.jar
```
