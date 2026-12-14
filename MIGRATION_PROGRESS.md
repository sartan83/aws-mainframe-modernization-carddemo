# CardDemo Java 21 Migration Progress

> **Repository**: `sartan83/aws-mainframe-modernization-carddemo`
> **Scope**: `full-all-modules` (Core Online + Core Batch + ASM + IMS/DB2/MQ, DB2 Tran Type, VSAM/MQ)
> **Inventory Reference**: [`docs/MIGRATION_INVENTORY.md`](docs/MIGRATION_INVENTORY.md)

## Live Step Tracker (23 Steps: `s1.1`–`s5.4`)

| Step | Phase | Deliverable | Target Module / Boundary | Dependencies | Status | PR / Notes |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `s1.1` | P1 | Lock migration scope, inventory, and pilot value baseline | `docs/MIGRATION_INVENTORY.md`, `MIGRATION_PROGRESS.md` | — | **Done** | 329 repo files audited; 44 COBOL, 2 ASM, 21 BMS, 41 CPY, 61 JCL/PROC mapped 1-to-1 |
| `s1.2` | P1 | Scaffold Java 21 multi-module build and CI | `modern/pom.xml`, module stubs, `docker-compose.yml`, `.github/workflows/modern-ci.yml` | — | Pending | — |
| `s1.3` | P1 | Build PostgreSQL schema, entities, and EBCDIC codecs | `modern/carddemo-data/**` | `s1.2` | Pending | — |
| `s1.4` | P1 | Implement shared CICS utilities and golden harness | `modern/carddemo-common/**`, `tools/golden/**` | `s1.2` | Pending | — |
| `s2.1` | P2 | Migrate Sign-on and Main/Admin Menus (`CC00`, `CM00`, `CA00`) | `modern/carddemo-online-auth/**` | `s1.3`, `s1.4` | Pending | — |
| `s2.2` | P2 | Migrate User Security Administration screens (`CU00`–`CU03`) | `modern/carddemo-online-users/**` | `s1.3`, `s1.4` | Pending | — |
| `s2.3` | P2 | Migrate Account View and Update screens (`CAVW`, `CAUP`) | `modern/carddemo-online-accounts/**` | `s1.3`, `s1.4` | Pending | — |
| `s2.4` | P2 | Migrate Credit Card List, View, and Update (`CCLI`, `CCDL`, `CCUP`) | `modern/carddemo-online-cards/**` | `s1.3`, `s1.4` | Pending | — |
| `s2.5` | P2 | Migrate Transactions and Report Request screens (`CT00`–`CT02`, `CR00`) | `modern/carddemo-online-transactions/**` | `s1.3`, `s1.4` | Pending | — |
| `s2.6` | P2 | Migrate Bill Payment screen (`CB00`) | `modern/carddemo-online-billpay/**` | `s1.3`, `s1.4` | Pending | — |
| `s2.7` | P2 | Migrate optional online IMS, DB2, MQ modules (`CPVS`, `CPVD`, `CP00`, `CTLI`, `CTTU`, `CDRA`, `CDRD`) | `modern/carddemo-online-extensions/**` | `s1.3`, `s1.4` | Pending | — |
| `s3.1` | P3 | Migrate Daily Transaction Posting and Reporting batch (`CBTRN01C`–`03C`) | `modern/carddemo-batch-posting/**` | `s1.3`, `s1.4` | Pending | — |
| `s3.2` | P3 | Migrate Interest Calculation and Statement Generation batch (`CBACT04C`, `CBSTM03A`/`B`) | `modern/carddemo-batch-statements/**` | `s1.3`, `s1.4` | Pending | — |
| `s3.3` | P3 | Migrate Core File Reader and Print utilities (`CBACT01C`–`03C`, `CBCUS01C`, `COBSWAIT`) | `modern/carddemo-batch-readers/**` | `s1.3`, `s1.4` | Pending | — |
| `s3.4` | P3 | Migrate Branch Migration Export and Import jobs (`CBEXPORT`, `CBIMPORT`) | `modern/carddemo-batch-migration/**` | `s1.3`, `s1.4` | Pending | — |
| `s3.5` | P3 | Migrate optional batch jobs and scheduler DAG (`CBPAUP0C`, `COBTUPDT`, IMS load/unload, CA-7/Control-M) | `modern/carddemo-batch-orchestrator/**` | `s1.3`, `s1.4` | Pending | — |
| `s4.1` | P4 | Build deterministic EBCDIC, IMS, DB2 data loader | `modern/carddemo-loader/**` | `s1.3` | Pending | — |
| `s4.2` | P4 | Assemble `carddemo-app` and integrate all modules | `modern/carddemo-app/**` | `s2.1`–`s4.1` | Pending | — |
| `s4.3` | P4 | Run golden-master parity suite and document exceptions | `modern/carddemo-parity-tests/**`, `docs/PARITY_EXCEPTIONS.md` | `s4.2` | Pending | — |
| `s5.1` | P5 | Run full E2E verification on fresh data | `modern/carddemo-e2e/**` | `s4.2`, `s4.3` | Pending | — |
| `s5.2` | P5 | Build k6 performance baseline and data generator | `modern/perf/**` | `s4.2` | Pending | — |
| `s5.3` | P5 | Add OWASP Dependency-Check and CodeQL security CI | `.github/workflows/modern-security.yml`, `modern/security/**` | `s4.2` | Pending | — |
| `s5.4` | P5 | Deliver E2E report and demo video recording | `docs/E2E_VERIFICATION_REPORT.md` + recording | `s5.1`–`s5.3` | Pending | — |

## Phase Summary

| Phase | Total Steps | Done | In Progress | Pending |
| :--- | ---: | ---: | ---: | ---: |
| P1 — Scoping, Discovery & Shared Foundation | 4 | 1 | 0 | 3 |
| P2 — Online CICS & Extensions | 7 | 0 | 0 | 7 |
| P3 — Batch Jobs, Utilities & Schedulers | 5 | 0 | 0 | 5 |
| P4 — Data Loader, Assembly & Golden Parity | 3 | 0 | 0 | 3 |
| P5 — E2E, Performance, Security & Demo Proof | 4 | 0 | 0 | 4 |
| **Total** | **23** | **1** | **0** | **22** |
