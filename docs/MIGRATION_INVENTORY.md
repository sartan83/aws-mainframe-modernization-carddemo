# CardDemo Migration Inventory, Ownership Matrix & Pilot Value Baseline

> **Repository**: `sartan83/aws-mainframe-modernization-carddemo`
> **Plan Step**: `s1.1` (Phase 1 — Scoping, Discovery & Shared Foundation)
> **Scope**: `full-all-modules` (Core VSAM Online + Core Batch + Assembler + Optional IMS/DB2/MQ, DB2 Transaction Type, and VSAM/MQ Extensions)
> **Target Stack**: Java 21, Spring Boot 3.x multi-module Maven modular monolith under `modern/`, PostgreSQL + Flyway, REST + Thymeleaf/HTMX UI, GnuCOBOL golden-master parity + E2E verification.

---

## 1. Confirmed Architecture & Platform Assumptions

### 1.1 Confirmed Migration Decisions

| Decision ID | Selection | Summary |
| :--- | :--- | :--- |
| `d-scope` | `full-all-modules` | All core online CICS, core batch, ASM utilities, schedulers, plus all 3 optional extensions (`app-authorization-ims-db2-mq`, `app-transaction-type-db2`, `app-vsam-mq`). |
| `d-arch-pattern` | `spring-boot-modular-monolith` | Java 21, Spring Boot 3.x, 18-module Maven reactor under `modern/`. |
| `d-ui-layer` | `rest-plus-thymeleaf` | JSON REST API + Thymeleaf/HTMX web UI mirroring all 3270 BMS screen flows and PF-key navigation. |
| `d-ims-datatypes` | `postgres-relational-bigdecimal` | Normalized PostgreSQL + Flyway migrations + `BigDecimal` monetary math + EBCDIC CP037 / COMP-3 / zoned-decimal codecs. |
| `d-subtx-pattern` | `spring-services-session-dto` | Typed Spring services + HTTP session / COMMAREA DTO replacing CICS `XCTL` / `COMMAREA` pseudo-conversational state. |
| `d-validation-mode` | `golden-set-plus-ui-e2e` | GnuCOBOL golden-master parity suite + full E2E/regression suite on fresh loaded data + video proof. |
| `d-deploy-target` | `local-docker-compose` | Docker Compose stack (PostgreSQL + Spring Boot executable JAR). |

### 1.2 Mainframe Platform Assumptions
- **Source platform**: IBM z/OS (CICS TS, VSAM KSDS/AIX/ESDS/RRDS, Db2 for z/OS, IMS DB HIDAM/GSAM, IBM MQ, RACF, IBM Language Environment, CA-7 & Control-M).
- **Source control**: All mainframe source artifacts and binary EBCDIC sample datasets are already committed in Git on `main`; no live mainframe connection or `$INDFILE` extraction is required.
- **Runtime character set**: Sample datasets under `app/data/EBCDIC/` and `app/app-authorization-ims-db2-mq/data/EBCDIC/` are encoded in IBM EBCDIC CP037 with packed-decimal (`COMP-3`), binary (`COMP`), and signed zoned-decimal overpunch fields.

---

## 2. Verified Repository Artifact Counts

Every file in the repository (excluding `.git/`) was audited directly from disk. Total: **329 files** (including **30,175 lines** of COBOL across 44 programs).

| Category | Verified Count | Breakdown & Reconciliation Notes |
| :--- | ---: | :--- |
| **COBOL Programs (`.cbl`/`.CBL`)** | **44** | Core `app/cbl/`: **31** (17 online CICS + 13 batch + 1 shared date subroutine `CSUTLDTC.cbl`). Optional: **13** (8 IMS/DB2/MQ + 3 DB2 + 2 VSAM/MQ). |
| **Assembler & Macros (`.asm`/`.mac`)** | **4** | `app/asm/`: **2** (`COBDATFT.asm`, `MVSWAIT.asm`); `app/maclib/`: **2** (`ASMWAIT.mac`, `COCDATFT.mac`). |
| **BMS 3270 Maps (`.bms`)** | **21** | Core `app/bms/`: **17**; IMS/DB2/MQ: **2** (`COPAU00`, `COPAU01`); DB2: **2** (`COTRTLI`, `COTRTUP`). |
| **Generated BMS Copybooks (`cpy-bms/`)** | **21** | Core `app/cpy-bms/`: **17** (excl. `.gitkeep`); IMS/DB2/MQ: **2**; DB2: **2**. |
| **Data & Shared Copybooks (`cpy/`)** | **41** | Core `app/cpy/`: **30** (incl. dead `UNUSED1Y.cpy`); IMS/DB2/MQ: **9**; DB2: **2**. |
| **DB2 DCLGENs (`dcl/`)** | **3** | IMS/DB2/MQ: **1** (`AUTHFRDS.dcl`); DB2: **2** (`DCLTRCAT.dcl`, `DCLTRTYP.dcl`). |
| **JCL & PROC (`.jcl`/`.JCL`/`.prc`)** | **61** | Core `app/jcl/`: **38**; Core `app/proc/`: **2**; Optional `jcl/`: **8** (5 IMS/DB2/MQ + 3 DB2); `samples/jcl/` + `samples/proc/`: **13** (9 + 4). |
| **DB2 DDL & Control (`ddl/` + `ctl/`)** | **14** | `ddl/`: **6** (2 IMS/DB2/MQ + 4 DB2); `ctl/`: **8** (1 core `app/ctl/REPROCT.ctl` + 7 DB2). |
| **IMS DBD & PSB (`ims/`)** | **8** | 4 DBDs (`DBPAUTP0`, `DBPAUTX0`, `PADFLDBD`, `PASFLDBD`) + 4 PSBs (`DLIGSAMP`, `PAUTBUNL`, `PSBPAUTB`, `PSBPAUTL`). |
| **CICS CSD Definitions (`csd/`)** | **4** | `app/csd/CARDDEMO.CSD` + 3 optional CSDs (`CRDDEMO2.csd`, `CRDDEMOD.csd`, `CRDDEMOM.csd`) (excl. `.gitkeep`). |
| **Scheduler Definitions (`app/scheduler/`)** | **2** | `CardDemo.ca7` (CA-7) + `CardDemo.controlm` (Control-M). |
| **Sample Datasets (`data/`)** | **23** | `app/data/ASCII/`: **9**; `app/data/EBCDIC/`: **13** (excl. `.gitkeep`; `ACCDATA.PS` is a byte-identical duplicate of `ACCTDATA.PS`); IMS EBCDIC: **1**. |
| **Catalog, Diagrams, Runtimes, Scripts, Docs, `.gitkeep`** | **83** | `app/catlg/LISTCAT.txt` (1), `diagrams/` (12), `samples/m2/` (2 zips), `scripts/` (11), `scripts/markers/` (45), root & module docs/meta (9), `.gitkeep` (3). |
| **Grand Total (excl. `.git`)** | **329** | **100% of repository files accounted for.** |

---

## 3. Target Java 21 Module & File-Boundary Ownership Matrix

Parallel worker sessions own disjoint directories so PRs merge cleanly into `main` without conflicts.

| Step | Phase | Target Maven Module / Path | Strict File Boundary | Depends On |
| :--- | :--- | :--- | :--- | :--- |
| `s1.1` | P1 | Documentation & Tracker | `docs/MIGRATION_INVENTORY.md`, `MIGRATION_PROGRESS.md` | — |
| `s1.2` | P1 | Parent POM, Compose, CI | `modern/pom.xml`, `modern/*/pom.xml` (stubs), `modern/docker-compose.yml`, `.github/workflows/modern-ci.yml` | — |
| `s1.3` | P1 | `carddemo-data` | `modern/carddemo-data/**` (Flyway SQL, JPA entities, repositories, EBCDIC/COMP-3/zoned codecs) | `s1.2` |
| `s1.4` | P1 | `carddemo-common` + Golden Harness | `modern/carddemo-common/**`, `tools/golden/**` (CICS session/COMMAREA DTO, `CSUTLDTC`, `COBDATFT`, `MVSWAIT`, GnuCOBOL harness) | `s1.2` |
| `s2.1` | P2 | `carddemo-online-auth` | `modern/carddemo-online-auth/**` (`COSGN00C`, `COMEN01C`, `COADM01C`) | `s1.3`, `s1.4` |
| `s2.2` | P2 | `carddemo-online-users` | `modern/carddemo-online-users/**` (`COUSR00C`–`COUSR03C`) | `s1.3`, `s1.4` |
| `s2.3` | P2 | `carddemo-online-accounts` | `modern/carddemo-online-accounts/**` (`COACTVWC`, `COACTUPC`) | `s1.3`, `s1.4` |
| `s2.4` | P2 | `carddemo-online-cards` | `modern/carddemo-online-cards/**` (`COCRDLIC`, `COCRDSLC`, `COCRDUPC`) | `s1.3`, `s1.4` |
| `s2.5` | P2 | `carddemo-online-transactions` | `modern/carddemo-online-transactions/**` (`COTRN00C`–`COTRN02C`, `CORPT00C`) | `s1.3`, `s1.4` |
| `s2.6` | P2 | `carddemo-online-billpay` | `modern/carddemo-online-billpay/**` (`COBIL00C`) | `s1.3`, `s1.4` |
| `s2.7` | P2 | `carddemo-online-extensions` | `modern/carddemo-online-extensions/**` (`COPAUS0C`, `COPAUS1C`, `COPAUS2C`, `COPAUA0C`, `COTRTLIC`, `COTRTUPC`, `COACCT01`, `CODATE01`) | `s1.3`, `s1.4` |
| `s3.1` | P3 | `carddemo-batch-posting` | `modern/carddemo-batch-posting/**` (`CBTRN01C`, `CBTRN02C`, `CBTRN03C`) | `s1.3`, `s1.4` |
| `s3.2` | P3 | `carddemo-batch-statements` | `modern/carddemo-batch-statements/**` (`CBACT04C`, `CBSTM03A`, `CBSTM03B`) | `s1.3`, `s1.4` |
| `s3.3` | P3 | `carddemo-batch-readers` | `modern/carddemo-batch-readers/**` (`CBACT01C`, `CBACT02C`, `CBACT03C`, `CBCUS01C`, `COBSWAIT`) | `s1.3`, `s1.4` |
| `s3.4` | P3 | `carddemo-batch-migration` | `modern/carddemo-batch-migration/**` (`CBEXPORT`, `CBIMPORT`) | `s1.3`, `s1.4` |
| `s3.5` | P3 | `carddemo-batch-orchestrator` | `modern/carddemo-batch-orchestrator/**` (`CBPAUP0C`, `COBTUPDT`, `DBUNLDGS`, `PAUDBLOD`, `PAUDBUNL`, JCL/CA-7/Control-M DAG) | `s1.3`, `s1.4` |
| `s4.1` | P4 | `carddemo-loader` | `modern/carddemo-loader/**` (Deterministic EBCDIC + IMS + DB2 sample data loader) | `s1.3` |
| `s4.2` | P4 | `carddemo-app` | `modern/carddemo-app/**` (Executable Spring Boot app, layout/nav wiring, Docker image) | `s2.1`–`s4.1` |
| `s4.3` | P4 | `carddemo-parity-tests` | `modern/carddemo-parity-tests/**`, `docs/PARITY_EXCEPTIONS.md` | `s4.2` |
| `s5.1` | P5 | `carddemo-e2e` | `modern/carddemo-e2e/**` (Full E2E/regression tests on fresh data) | `s4.2`, `s4.3` |
| `s5.2` | P5 | Performance Tooling | `modern/perf/**` (k6 scripts, deterministic 1000x data generator, batch harness, baseline report) | `s4.2` |
| `s5.3` | P5 | Security CI | `.github/workflows/modern-security.yml`, `modern/security/**` (OWASP Dependency-Check + CodeQL) | `s4.2` |
| `s5.4` | P5 | Final E2E Report & Video | `docs/E2E_VERIFICATION_REPORT.md` + demo video recording | `s5.1`–`s5.3` |

---

## 4. Complete 1-to-1 Artifact Inventory

### 4.1 Core Online CICS Programs & Shared Utility (`app/cbl/` — 18 files)

| Source File | Lines | Trans ID | BMS Map | Subroutines / Middleware | Target Module | Plan Step |
| :--- | ---: | :--- | :--- | :--- | :--- | :--- |
| `app/cbl/COSGN00C.cbl` | 260 | `CC00` | `COSGN00` | CICS | `carddemo-online-auth` | `s2.1` |
| `app/cbl/COMEN01C.cbl` | 308 | `CM00` | `COMEN01` | CICS | `carddemo-online-auth` | `s2.1` |
| `app/cbl/COADM01C.cbl` | 288 | `CA00` | `COADM01` | CICS | `carddemo-online-auth` | `s2.1` |
| `app/cbl/COUSR00C.cbl` | 695 | `CU00` | `COUSR00` | CICS | `carddemo-online-users` | `s2.2` |
| `app/cbl/COUSR01C.cbl` | 299 | `CU01` | `COUSR01` | CICS | `carddemo-online-users` | `s2.2` |
| `app/cbl/COUSR02C.cbl` | 414 | `CU02` | `COUSR02` | CICS | `carddemo-online-users` | `s2.2` |
| `app/cbl/COUSR03C.cbl` | 359 | `CU03` | `COUSR03` | CICS | `carddemo-online-users` | `s2.2` |
| `app/cbl/COACTVWC.cbl` | 941 | `CAVW` | `COACTVW` | CICS | `carddemo-online-accounts` | `s2.3` |
| `app/cbl/COACTUPC.cbl` | 4,236 | `CAUP` | `COACTUP` | CICS | `carddemo-online-accounts` | `s2.3` |
| `app/cbl/COCRDLIC.cbl` | 1,459 | `CCLI` | `COCRDLI` | CICS | `carddemo-online-cards` | `s2.4` |
| `app/cbl/COCRDSLC.cbl` | 887 | `CCDL` | `COCRDSL` | CICS | `carddemo-online-cards` | `s2.4` |
| `app/cbl/COCRDUPC.cbl` | 1,560 | `CCUP` | `COCRDUP` | CICS | `carddemo-online-cards` | `s2.4` |
| `app/cbl/COTRN00C.cbl` | 699 | `CT00` | `COTRN00` | CICS | `carddemo-online-transactions` | `s2.5` |
| `app/cbl/COTRN01C.cbl` | 330 | `CT01` | `COTRN01` | CICS | `carddemo-online-transactions` | `s2.5` |
| `app/cbl/COTRN02C.cbl` | 783 | `CT02` | `COTRN02` | CICS, `CALL 'CSUTLDTC'` | `carddemo-online-transactions` | `s2.5` |
| `app/cbl/CORPT00C.cbl` | 649 | `CR00` | `CORPT00` | CICS (TDQ/INTRDR), `CALL 'CSUTLDTC'` | `carddemo-online-transactions` | `s2.5` |
| `app/cbl/COBIL00C.cbl` | 572 | `CB00` | `COBIL00` | CICS | `carddemo-online-billpay` | `s2.6` |
| `app/cbl/CSUTLDTC.cbl` | 157 | — | — | Shared date validation (`CALL 'CEEDAYS'`) | `carddemo-common` | `s1.4` |

### 4.2 Core Batch COBOL Programs (`app/cbl/` — 13 files)

| Source File | Lines | Primary JCL | Calls / Function | Target Module | Plan Step |
| :--- | ---: | :--- | :--- | :--- | :--- |
| `app/cbl/CBTRN01C.cbl` | 494 | — | `CEE3ABD`; daily transaction file verification reader | `carddemo-batch-posting` | `s3.1` |
| `app/cbl/CBTRN02C.cbl` | 731 | `POSTTRAN.jcl` | `CEE3ABD`; daily transaction posting, rejects & balance updates | `carddemo-batch-posting` | `s3.1` |
| `app/cbl/CBTRN03C.cbl` | 649 | `TRANREPT.jcl` | `CEE3ABD`; sorted transaction detail report generator | `carddemo-batch-posting` | `s3.1` |
| `app/cbl/CBACT04C.cbl` | 652 | `INTCALC.jcl` | `CEE3ABD`; monthly interest calculation by disclosure group | `carddemo-batch-statements` | `s3.2` |
| `app/cbl/CBSTM03A.CBL` | 924 | `CREASTMT.JCL` | `CBSTM03B`, `CEE3ABD`; plain & HTML card statement generation (PSA/TCB/TIOT walk) | `carddemo-batch-statements` | `s3.2` |
| `app/cbl/CBSTM03B.CBL` | 230 | `CREASTMT.JCL` | File I/O subroutine for `CBSTM03A` (TRNX, XREF, CUST, ACCT) | `carddemo-batch-statements` | `s3.2` |
| `app/cbl/CBACT01C.cbl` | 430 | `READACCT.jcl` | `CEE3ABD`, `COBDATFT`; account file reader & multi-format extract | `carddemo-batch-readers` | `s3.3` |
| `app/cbl/CBACT02C.cbl` | 178 | `READCARD.jcl` | `CEE3ABD`; card file sequential reader/printer | `carddemo-batch-readers` | `s3.3` |
| `app/cbl/CBACT03C.cbl` | 178 | `READXREF.jcl` | `CEE3ABD`; card cross-reference reader/printer | `carddemo-batch-readers` | `s3.3` |
| `app/cbl/CBCUS01C.cbl` | 178 | `READCUST.jcl` | `CEE3ABD`; customer file reader/printer | `carddemo-batch-readers` | `s3.3` |
| `app/cbl/COBSWAIT.cbl` | 41 | `WAITSTEP.jcl` | `MVSWAIT`; batch job sleep/wait wrapper | `carddemo-batch-readers` | `s3.3` |
| `app/cbl/CBEXPORT.cbl` | 582 | `CBEXPORT.jcl` | `CEE3ABD`; multi-record branch migration export | `carddemo-batch-migration` | `s3.4` |
| `app/cbl/CBIMPORT.cbl` | 487 | `CBIMPORT.jcl` | `CEE3ABD`; branch migration import & validation | `carddemo-batch-migration` | `s3.4` |

### 4.3 Optional Extension COBOL Programs (13 files)

| Source File | Lines | Trans / Job | Middleware | Function | Target Module | Plan Step |
| :--- | ---: | :--- | :--- | :--- | :--- | :--- |
| `app/app-authorization-ims-db2-mq/cbl/COPAUS0C.cbl` | 1,032 | `CPVS` (`COPAU00`) | CICS, IMS | Pending authorization summary screen | `carddemo-online-extensions` | `s2.7` |
| `app/app-authorization-ims-db2-mq/cbl/COPAUS1C.cbl` | 604 | `CPVD` (`COPAU01`) | CICS, IMS | Pending authorization detail & fraud toggle | `carddemo-online-extensions` | `s2.7` |
| `app/app-authorization-ims-db2-mq/cbl/COPAUS2C.cbl` | 244 | `LINK` from `COPAUS1C` | CICS, DB2 | Insert/delete fraud record in `AUTHFRDS` | `carddemo-online-extensions` | `s2.7` |
| `app/app-authorization-ims-db2-mq/cbl/COPAUA0C.cbl` | 1,026 | `CP00` | CICS, IMS, MQ | MQ-triggered POS authorization approval/decline | `carddemo-online-extensions` | `s2.7` |
| `app/app-authorization-ims-db2-mq/cbl/CBPAUP0C.cbl` | 386 | `CBPAUP0J.jcl` | IMS (BMP) | Purge expired pending authorizations | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-authorization-ims-db2-mq/cbl/DBUNLDGS.CBL` | 366 | `UNLDGSAM.JCL` | IMS (`CBLTDLI`) | Unload IMS pending auth DB to GSAM | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-authorization-ims-db2-mq/cbl/PAUDBLOD.CBL` | 369 | `LOADPADB.JCL` | IMS (`CBLTDLI`) | Load IMS pending auth DB from sequential files | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-authorization-ims-db2-mq/cbl/PAUDBUNL.CBL` | 317 | `UNLDPADB.JCL` | IMS (`CBLTDLI`) | Unload IMS pending auth DB to flat files | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-transaction-type-db2/cbl/COTRTLIC.cbl` | 2,098 | `CTLI` (`COTRTLI`) | CICS, DB2 | Transaction type list/inline edit/delete (cursors) | `carddemo-online-extensions` | `s2.7` |
| `app/app-transaction-type-db2/cbl/COTRTUPC.cbl` | 1,702 | `CTTU` (`COTRTUP`) | CICS, DB2 | Transaction type add/edit screen | `carddemo-online-extensions` | `s2.7` |
| `app/app-transaction-type-db2/cbl/COBTUPDT.cbl` | 237 | `MNTTRDB2.jcl` | DB2 | Batch maintenance of `TRANSACTION_TYPE` table | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-vsam-mq/cbl/COACCT01.cbl` | 620 | `CDRA` | CICS, MQ | Account details inquiry via MQ request/response | `carddemo-online-extensions` | `s2.7` |
| `app/app-vsam-mq/cbl/CODATE01.cbl` | 524 | `CDRD` | CICS, MQ | System date inquiry via MQ request/response | `carddemo-online-extensions` | `s2.7` |

### 4.4 IBM Assembler & Macro Library (`app/asm/` & `app/maclib/` — 4 files)

| Source File | Lines | Purpose | Target Module | Plan Step |
| :--- | ---: | :--- | :--- | :--- |
| `app/asm/COBDATFT.asm` | 84 | Date format conversion (`YYYY-MM-DD` / `YYMMDD` / `YYYYMMDD`) called by `CBACT01C` | `carddemo-common` | `s1.4` |
| `app/asm/MVSWAIT.asm` | 30 | `STIMER WAIT` centisecond timer called by `COBSWAIT` | `carddemo-common` | `s1.4` |
| `app/maclib/COCDATFT.mac` | 22 | Assembler macro for `COBDATFT` parameter linkage | `carddemo-common` | `s1.4` |
| `app/maclib/ASMWAIT.mac` | 20 | Assembler macro for `MVSWAIT` timer linkage | `carddemo-common` | `s1.4` |

### 4.5 BMS 3270 Maps & Generated BMS Copybooks (21 `.bms` + 21 `cpy-bms` = 42 files)

| BMS Map File | Generated Copybook | Screen / Program | Target Module | Plan Step |
| :--- | :--- | :--- | :--- | :--- |
| `app/bms/COSGN00.bms` | `app/cpy-bms/COSGN00.CPY` | Sign-on (`COSGN00C`) | `carddemo-online-auth` | `s2.1` |
| `app/bms/COMEN01.bms` | `app/cpy-bms/COMEN01.CPY` | Main Menu (`COMEN01C`) | `carddemo-online-auth` | `s2.1` |
| `app/bms/COADM01.bms` | `app/cpy-bms/COADM01.CPY` | Admin Menu (`COADM01C`) | `carddemo-online-auth` | `s2.1` |
| `app/bms/COUSR00.bms` | `app/cpy-bms/COUSR00.CPY` | List Users (`COUSR00C`) | `carddemo-online-users` | `s2.2` |
| `app/bms/COUSR01.bms` | `app/cpy-bms/COUSR01.CPY` | Add User (`COUSR01C`) | `carddemo-online-users` | `s2.2` |
| `app/bms/COUSR02.bms` | `app/cpy-bms/COUSR02.CPY` | Update User (`COUSR02C`) | `carddemo-online-users` | `s2.2` |
| `app/bms/COUSR03.bms` | `app/cpy-bms/COUSR03.CPY` | Delete User (`COUSR03C`) | `carddemo-online-users` | `s2.2` |
| `app/bms/COACTVW.bms` | `app/cpy-bms/COACTVW.CPY` | Account View (`COACTVWC`) | `carddemo-online-accounts` | `s2.3` |
| `app/bms/COACTUP.bms` | `app/cpy-bms/COACTUP.CPY` | Account Update (`COACTUPC`) | `carddemo-online-accounts` | `s2.3` |
| `app/bms/COCRDLI.bms` | `app/cpy-bms/COCRDLI.CPY` | Credit Card List (`COCRDLIC`) | `carddemo-online-cards` | `s2.4` |
| `app/bms/COCRDSL.bms` | `app/cpy-bms/COCRDSL.CPY` | Credit Card View (`COCRDSLC`) | `carddemo-online-cards` | `s2.4` |
| `app/bms/COCRDUP.bms` | `app/cpy-bms/COCRDUP.CPY` | Credit Card Update (`COCRDUPC`) | `carddemo-online-cards` | `s2.4` |
| `app/bms/COTRN00.bms` | `app/cpy-bms/COTRN00.CPY` | Transaction List (`COTRN00C`) | `carddemo-online-transactions` | `s2.5` |
| `app/bms/COTRN01.bms` | `app/cpy-bms/COTRN01.CPY` | Transaction View (`COTRN01C`) | `carddemo-online-transactions` | `s2.5` |
| `app/bms/COTRN02.bms` | `app/cpy-bms/COTRN02.CPY` | Transaction Add (`COTRN02C`) | `carddemo-online-transactions` | `s2.5` |
| `app/bms/CORPT00.bms` | `app/cpy-bms/CORPT00.CPY` | Transaction Reports (`CORPT00C`) | `carddemo-online-transactions` | `s2.5` |
| `app/bms/COBIL00.bms` | `app/cpy-bms/COBIL00.CPY` | Bill Payment (`COBIL00C`) | `carddemo-online-billpay` | `s2.6` |
| `app/app-authorization-ims-db2-mq/bms/COPAU00.bms` | `app/app-authorization-ims-db2-mq/cpy-bms/COPAU00.cpy` | Pending Auth Summary (`COPAUS0C`) | `carddemo-online-extensions` | `s2.7` |
| `app/app-authorization-ims-db2-mq/bms/COPAU01.bms` | `app/app-authorization-ims-db2-mq/cpy-bms/COPAU01.cpy` | Pending Auth Detail (`COPAUS1C`) | `carddemo-online-extensions` | `s2.7` |
| `app/app-transaction-type-db2/bms/COTRTLI.bms` | `app/app-transaction-type-db2/cpy-bms/COTRTLI.cpy` | Tran Type List (`COTRTLIC`) | `carddemo-online-extensions` | `s2.7` |
| `app/app-transaction-type-db2/bms/COTRTUP.bms` | `app/app-transaction-type-db2/cpy-bms/COTRTUP.cpy` | Tran Type Upsert (`COTRTUPC`) | `carddemo-online-extensions` | `s2.7` |

### 4.6 Data & Shared Copybooks (`cpy/` — 41 files) & DB2 DCLGENs (`dcl/` — 3 files)

#### Core Copybooks (`app/cpy/` — 30 files)

| Copybook | Lines | Top-Level Record / Role | Target Module | Plan Step |
| :--- | ---: | :--- | :--- | :--- |
| `app/cpy/CSUSR01Y.cpy` | 26 | `SEC-USER-DATA` (80 B user security record) | `carddemo-data` | `s1.3` |
| `app/cpy/CVACT01Y.cpy` | 20 | `ACCOUNT-RECORD` (300 B account master) | `carddemo-data` | `s1.3` |
| `app/cpy/CVACT02Y.cpy` | 14 | `CARD-RECORD` (150 B card master) | `carddemo-data` | `s1.3` |
| `app/cpy/CVACT03Y.cpy` | 11 | `CARD-XREF-RECORD` (50 B card-customer-account xref) | `carddemo-data` | `s1.3` |
| `app/cpy/CVCUS01Y.cpy` | 26 | `CUSTOMER-RECORD` (500 B customer master) | `carddemo-data` | `s1.3` |
| `app/cpy/CUSTREC.cpy` | 26 | `CUSTOMER-RECORD` (500 B; used by `CBSTM03A`; **has 36 TABs**) | `carddemo-data` | `s1.3` |
| `app/cpy/CVTRA01Y.cpy` | 13 | `TRAN-CAT-BAL-RECORD` (50 B category balance) | `carddemo-data` | `s1.3` |
| `app/cpy/CVTRA02Y.cpy` | 13 | `DIS-GROUP-RECORD` (50 B disclosure group interest rate) | `carddemo-data` | `s1.3` |
| `app/cpy/CVTRA03Y.cpy` | 10 | `TRAN-TYPE-RECORD` (60 B transaction type) | `carddemo-data` | `s1.3` |
| `app/cpy/CVTRA04Y.cpy` | 12 | `TRAN-CAT-RECORD` (60 B transaction category) | `carddemo-data` | `s1.3` |
| `app/cpy/CVTRA05Y.cpy` | 21 | `TRAN-RECORD` (350 B online transaction master) | `carddemo-data` | `s1.3` |
| `app/cpy/CVTRA06Y.cpy` | 21 | `DALYTRAN-RECORD` (350 B daily transaction input) | `carddemo-data` | `s1.3` |
| `app/cpy/CVEXPORT.cpy` | 103 | `EXPORT-RECORD` (500 B multi-type branch export/import) | `carddemo-data` | `s1.3` |
| `app/cpy/COSTM01.CPY` | 38 | `TRNX-RECORD` (350 B sorted statement transaction record) | `carddemo-batch-statements` | `s3.2` |
| `app/cpy/CVTRA07Y.cpy` | 73 | `TRANSACTION-DETAIL-REPORT` headers & detail lines | `carddemo-batch-posting` | `s3.1` |
| `app/cpy/COCOM01Y.cpy` | 47 | `CARDDEMO-COMMAREA` shared CICS session state | `carddemo-common` | `s1.4` |
| `app/cpy/CODATECN.cpy` | 52 | `CODATECN-REC` date conversion linkage for `COBDATFT` | `carddemo-common` | `s1.4` |
| `app/cpy/COTTL01Y.cpy` | 27 | `CCDA-SCREEN-TITLE` standard 3270 screen titles | `carddemo-common` | `s1.4` |
| `app/cpy/CSDAT01Y.cpy` | 58 | `WS-DATE-TIME` current date/time formatting | `carddemo-common` | `s1.4` |
| `app/cpy/CSLKPCDY.cpy` | 1,318 | US area codes, state codes, ZIP code validation tables | `carddemo-common` | `s1.4` |
| `app/cpy/CSMSG01Y.cpy` | 24 | `CCDA-COMMON-MESSAGES` standard CICS error messages | `carddemo-common` | `s1.4` |
| `app/cpy/CSMSG02Y.cpy` | 35 | Abend/error handling message area | `carddemo-common` | `s1.4` |
| `app/cpy/CSSETATY.cpy` | 30 | 3270 BMS field attribute constants | `carddemo-common` | `s1.4` |
| `app/cpy/CSSTRPFY.cpy` | 85 | Standard PF-key dispatch paragraph | `carddemo-common` | `s1.4` |
| `app/cpy/CSUTLDPY.cpy` | 375 | Date validation helper paragraphs (`CSUTLDTC` caller) | `carddemo-common` | `s1.4` |
| `app/cpy/CSUTLDWY.cpy` | 89 | Date validation working-storage fields | `carddemo-common` | `s1.4` |
| `app/cpy/CVCRD01Y.cpy` | 46 | Card/account screen working-storage communication fields | `carddemo-common` | `s1.4` |
| `app/cpy/COMEN02Y.cpy` | 101 | `CARDDEMO-MAIN-MENU-OPTIONS` menu option table | `carddemo-online-auth` | `s2.1` |
| `app/cpy/COADM02Y.cpy` | 62 | Admin menu option table (incl. DB2 options 5 & 6) | `carddemo-online-auth` | `s2.1` |
| `app/cpy/UNUSED1Y.cpy` | 10 | `UNUSED-DATA` — unreferenced dead copybook (retained for audit only) | N/A (dead code) | `s1.1` |

#### Optional Copybooks & DCLGENs (11 `.cpy` + 3 `.dcl` = 14 files)

| Source File | Lines | Purpose | Target Module | Plan Step |
| :--- | ---: | :--- | :--- | :--- |
| `app/app-authorization-ims-db2-mq/cpy/CIPAUSMY.cpy` | 31 | IMS root segment `PAUTSUM0` (pending auth summary) | `carddemo-data` | `s1.3` |
| `app/app-authorization-ims-db2-mq/cpy/CIPAUDTY.cpy` | 54 | IMS child segment `PAUTDTL1` (pending auth detail) | `carddemo-data` | `s1.3` |
| `app/app-authorization-ims-db2-mq/cpy/CCPAURQY.cpy` | 36 | MQ authorization request payload | `carddemo-online-extensions` | `s2.7` |
| `app/app-authorization-ims-db2-mq/cpy/CCPAURLY.cpy` | 24 | MQ authorization reply payload | `carddemo-online-extensions` | `s2.7` |
| `app/app-authorization-ims-db2-mq/cpy/CCPAUERY.cpy` | 40 | Authorization error log record | `carddemo-online-extensions` | `s2.7` |
| `app/app-authorization-ims-db2-mq/cpy/IMSFUNCS.cpy` | 26 | DL/I function codes (`GU`, `GN`, `GNP`, `ISRT`, `REPL`, `DLET`) | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-authorization-ims-db2-mq/cpy/PADFLPCB.CPY` | 26 | GSAM detail PCB mask | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-authorization-ims-db2-mq/cpy/PASFLPCB.CPY` | 26 | GSAM summary PCB mask | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-authorization-ims-db2-mq/cpy/PAUTBPCB.CPY` | 26 | IMS DB PCB mask (`PAUTBPCB`) | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-authorization-ims-db2-mq/dcl/AUTHFRDS.dcl` | 89 | DB2 DCLGEN for `AUTHFRDS` fraud table | `carddemo-data` | `s1.3` |
| `app/app-transaction-type-db2/cpy/CSDB2RPY.cpy` | 89 | DB2 SQLCA error formatting paragraph | `carddemo-online-extensions` | `s2.7` |
| `app/app-transaction-type-db2/cpy/CSDB2RWY.cpy` | 46 | DB2 SQLCA working-storage fields | `carddemo-online-extensions` | `s2.7` |
| `app/app-transaction-type-db2/dcl/DCLTRTYP.dcl` | 49 | DB2 DCLGEN for `TRANSACTION_TYPE` | `carddemo-data` | `s1.3` |
| `app/app-transaction-type-db2/dcl/DCLTRCAT.dcl` | 54 | DB2 DCLGEN for `TRANSACTION_TYPE_CATEGORY` | `carddemo-data` | `s1.3` |

### 4.7 JCL Jobs & Cataloged Procedures (61 files)

#### Core JCL (`app/jcl/` — 38 files) & Core PROCs (`app/proc/` — 2 files)

| Source File | Mainframe Utility / Program | Java 21 Equivalent | Target Module | Plan Step |
| :--- | :--- | :--- | :--- | :--- |
| `app/jcl/POSTTRAN.jcl` | `CBTRN02C` | Daily transaction posting job | `carddemo-batch-posting` | `s3.1` |
| `app/jcl/TRANREPT.jcl` | `PROC` (`TRANREPT.prc`), `SORT`, `CBTRN03C` | Transaction detail report job | `carddemo-batch-posting` | `s3.1` |
| `app/proc/TRANREPT.prc` | `SORT`, `CBTRN03C` | Reusable report procedure | `carddemo-batch-posting` | `s3.1` |
| `app/jcl/DALYREJS.jcl` | `IDCAMS` | Daily rejects dataset allocation | `carddemo-batch-posting` | `s3.1` |
| `app/jcl/REPTFILE.jcl` | `IDCAMS` | Report dataset allocation | `carddemo-batch-posting` | `s3.1` |
| `app/jcl/INTCALC.jcl` | `CBACT04C` | Interest calculation batch job | `carddemo-batch-statements` | `s3.2` |
| `app/jcl/CREASTMT.JCL` | `IDCAMS`, `SORT`, `IEFBR14`, `CBSTM03A` | Statement generation pipeline | `carddemo-batch-statements` | `s3.2` |
| `app/jcl/READACCT.jcl` | `IEFBR14`, `CBACT01C` | Account reader job | `carddemo-batch-readers` | `s3.3` |
| `app/jcl/READCARD.jcl` | `CBACT02C` | Card reader job | `carddemo-batch-readers` | `s3.3` |
| `app/jcl/READCUST.jcl` | `CBCUS01C` | Customer reader job | `carddemo-batch-readers` | `s3.3` |
| `app/jcl/READXREF.jcl` | `CBACT03C` | Cross-reference reader job | `carddemo-batch-readers` | `s3.3` |
| `app/jcl/WAITSTEP.jcl` | `COBSWAIT` | Wait step job | `carddemo-batch-readers` | `s3.3` |
| `app/jcl/PRTCATBL.jcl` | `IEFBR14`, `PROC`, `SORT` | Print category balance report | `carddemo-batch-readers` | `s3.3` |
| `app/jcl/CBEXPORT.jcl` | `IDCAMS`, `CBEXPORT` | Branch migration export job | `carddemo-batch-migration` | `s3.4` |
| `app/jcl/CBIMPORT.jcl` | `CBIMPORT` | Branch migration import job | `carddemo-batch-migration` | `s3.4` |
| `app/jcl/COMBTRAN.jcl` | `SORT`, `IDCAMS` | Combine backup + daily transactions | `carddemo-batch-orchestrator` | `s3.5` |
| `app/jcl/TRANBKP.jcl` | `PROC` (`REPROC.prc`), `IDCAMS` | Backup transaction store (must run before `COMBTRAN`) | `carddemo-batch-orchestrator` | `s3.5` |
| `app/proc/REPROC.prc` | `IDCAMS` (`REPRO`) | Reusable backup/repro step | `carddemo-batch-orchestrator` | `s3.5` |
| `app/jcl/CLOSEFIL.jcl` | `SDSF` (`CEMT SET FILE CLOSED`) | Batch window start (no-op / transactional lock in PostgreSQL) | `carddemo-batch-orchestrator` | `s3.5` |
| `app/jcl/OPENFIL.jcl` | `SDSF` (`CEMT SET FILE OPEN`) | Batch window end (no-op in PostgreSQL) | `carddemo-batch-orchestrator` | `s3.5` |
| `app/jcl/FTPJCL.JCL` | `FTP` | Export artifact transfer hook | `carddemo-batch-orchestrator` | `s3.5` |
| `app/jcl/TXT2PDF1.JCL` | `IKJEFT1B` (REXX/PDF) | Statement text-to-PDF conversion hook | `carddemo-batch-orchestrator` | `s3.5` |
| `app/jcl/INTRDRJ1.JCL`, `INTRDRJ2.JCL` | `IDCAMS`, `IEBGENER` (INTRDR) | Internal reader job submission chain | `carddemo-batch-orchestrator` | `s3.5` |
| `app/jcl/ACCTFILE.jcl`, `CARDFILE.jcl`, `CUSTFILE.jcl`, `DEFCUST.jcl`, `DISCGRP.jcl`, `DUSRSECJ.jcl`, `TCATBALF.jcl`, `TRANCATG.jcl`, `TRANFILE.jcl`, `TRANIDX.jcl`, `TRANTYPE.jcl`, `XREFFILE.jcl` | `IDCAMS`, `IEBGENER`, `SDSF` | Initial VSAM cluster define + `REPRO` load → Flyway + deterministic loader | `carddemo-loader` | `s4.1` |
| `app/jcl/DEFGDGB.jcl`, `DEFGDGD.jcl`, `ESDSRRDS.jcl` | `IDCAMS`, `IEBGENER`, `IEFBR14` | GDG base & ESDS/RRDS dataset definitions → versioned output tables/files | `carddemo-data` | `s1.3` |
| `app/jcl/CBADMCDJ.jcl` | `DFHCSDUP` | CICS CSD resource install → Spring Boot route/bean registration | `carddemo-app` | `s4.2` |

#### Optional Module JCL (8 files) & Sample Compile/Test JCL/PROCs (13 files)

| Source File(s) | Mainframe Utility / Program | Java 21 Equivalent | Target Module | Plan Step |
| :--- | :--- | :--- | :--- | :--- |
| `app/app-authorization-ims-db2-mq/jcl/CBPAUP0J.jcl` | `DFSRRC00` (`CBPAUP0C`) | Scheduled purge of expired authorizations | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-authorization-ims-db2-mq/jcl/DBPAUTP0.jcl`, `LOADPADB.JCL` | `DFSRRC00` (`PAUDBLOD`) | IMS pending auth initial DB load | `carddemo-loader` | `s4.1` |
| `app/app-authorization-ims-db2-mq/jcl/UNLDGSAM.JCL`, `UNLDPADB.JCL` | `DFSRRC00` (`DBUNLDGS`, `PAUDBUNL`) | IMS pending auth unload jobs | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-transaction-type-db2/jcl/CREADB21.jcl` | `IKJEFT01` (`DSNTEP4`) | DB2 schema + initial seed → Flyway + loader | `carddemo-data` / `carddemo-loader` | `s1.3`, `s4.1` |
| `app/app-transaction-type-db2/jcl/MNTTRDB2.jcl` | `IKJEFT01` (`COBTUPDT`) | Batch transaction type maintenance | `carddemo-batch-orchestrator` | `s3.5` |
| `app/app-transaction-type-db2/jcl/TRANEXTR.jcl` | `IKJEFT01` (`DSNTIAUL`), `IEBGENER` | Extract DB2 transaction types to flat/VSAM | `carddemo-batch-orchestrator` | `s3.5` |
| `samples/jcl/` (9 files: `BATCMP`, `BMSCMP`, `CICCMP`, `CICDBCMP`, `IMSMQCMP`, `LISTCAT`, `RACFCMDS`, `REPRTEST`, `SORTTEST`) & `samples/proc/` (4 files: `BLDCIDB2`, `BUILDBAT`, `BUILDBMS`, `BUILDONL`) | z/OS compile/bind/test samples | Superseded by Maven + GitHub Actions CI (`modern-ci.yml`) | `modern/pom.xml`, CI | `s1.2` |

### 4.8 DB2 DDL & Control Files (6 `.ddl` + 8 `.ctl` = 14 files)

| Source File(s) | Purpose | Target Module | Plan Step |
| :--- | :--- | :--- | :--- |
| `app/app-authorization-ims-db2-mq/ddl/AUTHFRDS.ddl`, `XAUTHFRD.ddl` | `AUTHFRDS` table & unique index DDL | `carddemo-data` (Flyway) | `s1.3` |
| `app/app-transaction-type-db2/ddl/TRNTYPE.ddl`, `XTRNTYPE.ddl`, `TRNTYCAT.ddl`, `XTRNTYCAT.ddl` | `TRANSACTION_TYPE` & `TRANSACTION_TYPE_CATEGORY` tables & indexes | `carddemo-data` (Flyway) | `s1.3` |
| `app/ctl/REPROCT.ctl`, `app/app-transaction-type-db2/ctl/REPROCT.ctl` | IDCAMS `REPRO` control cards | `carddemo-loader` | `s4.1` |
| `app/app-transaction-type-db2/ctl/DB2CREAT.ctl`, `DB2FREE.ctl`, `DB2LTCAT.ctl`, `DB2LTTYP.ctl`, `DB2TEP41.ctl`, `DB2TIAD1.ctl` | DB2 database/tablespace DDL, LOAD & UNLOAD control cards | `carddemo-data` / `carddemo-loader` | `s1.3`, `s4.1` |

### 4.9 IMS DBD & PSB Definitions (`app/app-authorization-ims-db2-mq/ims/` — 8 files)

| Source File(s) | Type | Purpose | Target Module | Plan Step |
| :--- | :--- | :--- | :--- | :--- |
| `DBPAUTP0.dbd`, `DBPAUTX0.dbd` | DBD | HIDAM primary DB & primary index (`PAUTSUM0` root → `PAUTDTL1` child) → normalized PostgreSQL tables with FK | `carddemo-data` | `s1.3` |
| `PADFLDBD.DBD`, `PASFLDBD.DBD` | DBD | GSAM sequential unload/load definitions for summary & detail | `carddemo-batch-orchestrator` | `s3.5` |
| `PSBPAUTB.psb`, `PSBPAUTL.psb`, `DLIGSAMP.PSB`, `PAUTBUNL.PSB` | PSB | Program Specification Blocks for online/BMP/load/unload access | `carddemo-online-extensions` / `carddemo-batch-orchestrator` | `s2.7`, `s3.5` |

### 4.10 CICS CSD & Scheduler Definitions (4 `.csd` + 2 scheduler = 6 files)

| Source File | Purpose | Target Module | Plan Step |
| :--- | :--- | :--- | :--- |
| `app/csd/CARDDEMO.CSD` | Core CICS transactions, programs, mapsets, VSAM files, TDQs | `carddemo-app` (routing/config) | `s4.2` |
| `app/app-authorization-ims-db2-mq/csd/CRDDEMO2.csd` | `CP00`, `CPVS`, `CPVD` transactions, MQ & IMS resources | `carddemo-online-extensions` | `s2.7` |
| `app/app-transaction-type-db2/csd/CRDDEMOD.csd` | `CTLI`, `CTTU` transactions & DB2 plans | `carddemo-online-extensions` | `s2.7` |
| `app/app-vsam-mq/csd/CRDDEMOM.csd` | `CDRA`, `CDRD` transactions & MQ queue defs | `carddemo-online-extensions` | `s2.7` |
| `app/scheduler/CardDemo.ca7` | CA-7 batch schedule & job predecessor graph (570 lines) | `carddemo-batch-orchestrator` | `s3.5` |
| `app/scheduler/CardDemo.controlm` | Control-M batch workflow XML/definition (92 lines) | `carddemo-batch-orchestrator` | `s3.5` |

### 4.11 Sample Datasets (23 files)

| Dataset File | Format / LRECL | Verified Records | Copybook | Target Module | Plan Step |
| :--- | :--- | ---: | :--- | :--- | :--- |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.USRSEC.PS` | FB 80 | 10 | `CSUSR01Y` | `carddemo-loader` | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.ACCTDATA.PS` | FB 300 | 50 | `CVACT01Y` | `carddemo-loader` | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.ACCDATA.PS` | FB 300 | 50 | `CVACT01Y` (byte-identical duplicate of `ACCTDATA.PS`) | `carddemo-loader` (skip duplicate) | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.CARDDATA.PS` | FB 150 | 50 | `CVACT02Y` | `carddemo-loader` | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.CUSTDATA.PS` | FB 500 | 50 | `CVCUS01Y` | `carddemo-loader` | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.CARDXREF.PS` | FB 50 | 50 | `CVACT03Y` | `carddemo-loader` | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.DALYTRAN.PS` | FB 350 | 300 | `CVTRA06Y` | `carddemo-loader` | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.DALYTRAN.PS.INIT` | FB 350 | 1 | `CVTRA06Y` (LOW-VALUES init record — **not** a transaction) | `carddemo-loader` (skip) | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.DISCGRP.PS` | FB 50 | 51 | `CVTRA02Y` | `carddemo-loader` | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.TCATBALF.PS` | FB 50 | 50 | `CVTRA01Y` | `carddemo-loader` | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.TRANCATG.PS` | FB 60 | 18 | `CVTRA04Y` | `carddemo-loader` | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.TRANTYPE.PS` | FB 60 | 7 | `CVTRA03Y` | `carddemo-loader` | `s4.1` |
| `app/data/EBCDIC/AWS.M2.CARDDEMO.EXPORT.DATA.PS` | FB 500 | 500 | `CVEXPORT` | `carddemo-batch-migration` / `carddemo-parity-tests` | `s3.4`, `s4.3` |
| `app/app-authorization-ims-db2-mq/data/EBCDIC/AWS.M2.CARDDEMO.IMSDATA.DBPAUTP0.dat` | VB (51,736 B) | Variable IMS unload | `CIPAUSMY` / `CIPAUDTY` | `carddemo-loader` | `s4.1` |
| `app/data/ASCII/*.txt` (9 files: `acctdata`, `carddata`, `cardxref`, `custdata`, `dailytran`, `discgrp`, `tcatbal`, `trancatg`, `trantype`) | ASCII text | Mirrors EBCDIC | Corresponding `CV*` copybooks | `carddemo-parity-tests` (test fixtures) | `s4.3` |

### 4.12 Non-Runtime, Reference & Repository Metadata Files (83 files)
- `app/catlg/LISTCAT.txt` (1 file): z/OS IDCAMS catalog reference dump (informational for `s1.3` schema lengths/keys).
- `diagrams/` (12 files: 11 PNGs + `CARDDEMO-DataModel.drawio`): Architecture, flow, and screen mockups (reference for `s2.x` UI parity).
- `samples/m2/` (2 zips: `mf/CardDemo_runtime.zip`, `unikix/UniKix_CardDemo_runtime_v1.zip`): Vendor modernization runtime samples (out of scope, kept untouched).
- `scripts/` (11 files) & `scripts/markers/` (45 empty marker files): Mainframe upload/compile helper scripts (superseded by Maven/CI).
- Root & module documentation/meta (9 files: `.gitignore`, `CODE_OF_CONDUCT.md`, `CONTRIBUTING.md`, `LICENSE`, `NOTICE`, `README.md`, plus 3 optional module `README.md` files) and 3 `.gitkeep` placeholders.

---

## 5. External Dependencies & Runtime Replacements

| Mainframe Dependency | Used By | Java 21 / Spring Boot 3.x Replacement |
| :--- | :--- | :--- |
| IBM CICS TS (`EXEC CICS`, BMS, `XCTL`, `COMMAREA`, TDQ/INTRDR) | All 24 online programs | Spring MVC + Thymeleaf/HTMX + HTTP session `CardDemoSessionDto` + async batch trigger service |
| VSAM KSDS / AIX / ESDS / RRDS | Core online & batch | Normalized PostgreSQL 16 tables + Flyway migrations + Spring Data JPA repositories + B-tree indexes |
| IBM Db2 for z/OS (`EXEC SQL`, cursors, `DSNTEP4`, `DSNTIAUL`) | `COTRTLIC`, `COTRTUPC`, `COBTUPDT`, `COPAUS2C` | Same PostgreSQL instance (`authfrds`, `transaction_type`, `transaction_type_category`) via JPA/JDBC |
| IBM IMS DB (HIDAM `DBPAUTP0`/`DBPAUTX0`, `EXEC DLI`, `CBLTDLI`, GSAM) | `COPAUS0C`, `COPAUS1C`, `COPAUA0C`, `CBPAUP0C`, `PAUDBLOD`, `PAUDBUNL`, `DBUNLDGS` | Normalized parent/child PostgreSQL tables (`pending_auth_summary`, `pending_auth_detail`) with FK cascade |
| IBM MQ (`MQOPEN`/`MQGET`/`MQPUT`/`MQPUT1`/`MQCLOSE`) | `COPAUA0C`, `COACCT01`, `CODATE01` | Pluggable `MessageGateway` interface with in-process/DB-backed queue + REST trigger endpoints (optional JMS/MQ adapter) |
| IBM LE (`CEE3ABD`, `CEEDAYS`) | 12 batch programs, `CSUTLDTC` | Typed `AbendException` with abend code + `java.time.LocalDate` strict parser |
| Assembler (`COBDATFT`, `MVSWAIT`) | `CBACT01C`, `COBSWAIT` | Pure Java `DateFormatUtil` and `WaitService` in `carddemo-common` |
| JCL Utilities (`IDCAMS`, `DFSORT`, `IEBGENER`, `SDSF`, `FTP`, `TXT2PDF`) | 48 core + optional JCLs | Spring Batch / `carddemo-batch-orchestrator` DAG steps + Java `Comparator` sorting + PDF/export adapters |
| RACF / `USRSEC` | `COSGN00C`, `COUSR00C`–`COUSR03C` | Spring Security session auth backed by `sec_user` table (`ADMIN001`/`USER0001` roles preserved) |

---

## 6. Verified Data & GnuCOBOL Parity Gotchas

All items below were directly verified against `sartan83/aws-mainframe-modernization-carddemo` on `main`:

1. **Duplicate Account Dataset**: `AWS.M2.CARDDEMO.ACCDATA.PS` and `AWS.M2.CARDDEMO.ACCTDATA.PS` are byte-for-byte identical (15,000 B, SHA-256 `23167cdff65ca6df...`, 50 records). Loader (`s4.1`) must load only `ACCTDATA.PS`.
2. **`DALYTRAN.PS.INIT` Placeholder**: 350 bytes of `X'00'` (`LOW-VALUES`) with EBCDIC `'0'`/`'1'` (`0xF0`/`0xF1`). It initializes an empty KSDS on z/OS and must **not** be loaded as a business transaction.
3. **IMS Unload Variable Prefix (`IMSDATA.DBPAUTP0.dat`)**: 51,736 B file begins with `0058 0000 0080 0050 D7C1E4E3E2E4D4F0...` (`PAUTSUM0` in CP037 at offset 8). Records carry variable per-record RDW/segment headers rather than a fixed 36-byte prefix; the loader (`s4.1`) must parse segment length and segment name dynamically.
4. **`CUSTREC.cpy` Contains 36 TAB Characters**: `app/cpy/CUSTREC.cpy` has 36 `0x09` bytes, which breaks fixed-format GnuCOBOL compilation of `CBSTM03A.CBL`. The golden harness (`s1.4`) must expand tabs on a temporary harness copy without modifying `app/cpy/CUSTREC.cpy`.
5. **`CBSTM03A.CBL` z/OS Control-Block Walk & Table Limits**:
   - Lines 235–284 dereference `PSAPTR` → `TCB-BLOCK` → `TIOT-BLOCK` to print JCL job/step/DD names; this segfaults under GnuCOBOL on Linux and must be stubbed only in the golden harness copy.
   - `WS-CARD-TBL` has hardcoded `OCCURS 51 TIMES` and `OCCURS 10 TIMES` transactions per card. Java removes this silent overflow limit and records a documented Parity Exception (`PE`) in `docs/PARITY_EXCEPTIONS.md` (`s4.3`).
6. **`CBEXPORT.cbl` / `CBIMPORT.cbl` Binary Record Key**: Uses binary/numeric `RECORD KEY IS EXPORT-SEQUENCE-NUM` on an `INDEXED` file, which fails under GnuCOBOL `-std=ibm`; parity verification (`s4.3`) must handle this via harness key adaptation or documented PE.
7. **EBCDIC CP037 `HIGH-VALUES` & Zoned-Decimal Overpunch**:
   - CP037 `X'FF'` decodes to Unicode `U+009F` (not `U+00FF`); `88`-level `HIGH-VALUES`/`THRU` comparisons must preserve CP037 byte semantics.
   - z/OS signed zoned-decimal overpunch (`{A-I` positive, `}J-R` negative) diverges in GnuCOBOL unless `-fsign=EBCDIC` is passed; parity comparisons should compare monetary values numerically (`BigDecimal`) as well as byte-level where applicable.
8. **Batch Window Ordering (`TRANBKP` → `COMBTRAN`)**: `COMBTRAN.jcl` reads `TRANSACT.BKUP(0)`, so the orchestrator (`s3.5`) must run `TRANBKP` before `COMBTRAN` in the full batch cycle.
9. **Dead Copybook**: `app/cpy/UNUSED1Y.cpy` (`UNUSED-DATA`) is unreferenced by any program and requires no Java entity.

---

## 7. Target Timeline & Manual-vs-AI Pilot Value Baseline

### 7.1 Effort & Timeline Comparison (Full Scope: 44 COBOL, 2 ASM, 21 BMS, 41 CPY, 48 App JCL/PROC, 3 Optional Extensions)

| Phase | Plan Steps | Traditional Manual Effort (Eng-Days) | AI-Assisted Parallel Effort (Devin Hours) | Wall-Clock Target (Parallel) | Acceleration Factor |
| :--- | :--- | ---: | ---: | :--- | :--- |
| **P1 — Discovery & Shared Foundation** | `s1.1`–`s1.4` | 18 days | 6–8 hrs | Day 1 (parallel `s1.1`/`s1.2` → `s1.3`/`s1.4`) | ~20× |
| **P2 — Online CICS + Extensions (24 programs, 21 BMS)** | `s2.1`–`s2.7` | 65 days | 18–24 hrs | Day 1–2 (7 parallel tracks) | ~24× |
| **P3 — Batch Jobs, Utilities & Schedulers (20 programs, 48 JCL/PROC)** | `s3.1`–`s3.5` | 45 days | 14–18 hrs | Day 2 (5 parallel tracks) | ~22× |
| **P4 — Data Loader, App Assembly & Golden Parity** | `s4.1`–`s4.3` | 22 days | 8–10 hrs | Day 2–3 | ~20× |
| **P5 — E2E, k6 Perf, Security CI & Video Proof** | `s5.1`–`s5.4` | 20 days | 8–10 hrs | Day 3 | ~18× |
| **Total (Full All Modules)** | **23 steps** | **170 eng-days (~8.5 eng-months)** | **54–70 agent-hrs** | **~3 calendar days** | **~21× effort / ~15–20× calendar** |

### 7.2 Pilot Confidence & Commitment Criteria
1. **Inventory Completeness**: 100% of the 329 repository files accounted for with zero orphaned programs, copybooks, BMS maps, or JCL jobs.
2. **Build & CI Gate**: Every PR merges cleanly to `main` (merge commits only) with green GitHub Actions (`modern-ci.yml`), zero file-boundary violations, and full unit/integration test pass.
3. **Behavioral Parity**: GnuCOBOL golden-master parity passes across all core batch jobs (`CBTRN02C`, `CBTRN03C`, `CBACT04C`, `CBSTM03A`, `CBACT01C`–`03C`, `CBCUS01C`, `CBEXPORT`/`CBIMPORT`) with every intentional divergence logged as a numbered PE in `docs/PARITY_EXCEPTIONS.md`.
4. **End-to-End & Non-Functional Proof**: Fresh EBCDIC/IMS/DB2 data load → all online user/admin/extension flows + full batch cycle verified E2E with recorded video (`s5.4`), k6 performance baseline (`s5.2`), and green OWASP Dependency-Check + CodeQL security CI (`s5.3`).
