# CardDemo Performance Baseline & ×1000 Data Generator

Repeatable performance harness for the modernized Java 21 / Spring Boot 3 CardDemo application (`modern/`).

## Components

| Path | Purpose |
| --- | --- |
| `generate_dataset.py` | Deterministic synthetic dataset generator (default `--scale 1000`, `--seed 20261214`). Produces PostgreSQL CSVs, `load.sql` (`\copy`), `manifest.json` (SHA-256 checksums), and a 350-byte fixed-width ASCII `dailytran.txt` (`CVTRA06Y.cpy`). |
| `load-dataset.sh` | Fast PostgreSQL bulk loader (`psql -f load.sql`, local `psql` or Docker container). |
| `k6/lib/assertions.js` | Shared CardDemo `ScreenResponse` assertions (`nextScreen != COSGN00/COSGN00C`, exact COBOL confirmation messages). |
| `k6/online-baseline.js` | Multi-scenario k6 online workload (`noCookiesReset: true`) covering `CC00`, `CM00`, `CAVW`, `CCLI`, `CCDL`, `CT00`, `CT01`, `CT02`, `CB00`, `CA00`, `CU00`. |
| `k6/batch-baseline.js` | k6 batch throughput/latency harness driving `GET /api/batch/jobs` and `POST /api/batch/full-cycle` (or single job via `BATCH_MODE=single`). |
| `run-baseline.sh` | End-to-end runner (generate -> load -> healthcheck -> online k6 -> batch k6). |
| `tests/test_generate_dataset.py` | Python `unittest` suite verifying byte-identical determinism, scaled row counts, FK integrity, and 350-byte `dailytran.txt` format. |

## Dataset Scale (`--scale 1000`)

| Table / Artifact | Baseline (`scale=1`) | Default (`scale=1000`) |
| --- | ---: | ---: |
| `custdat` | 50 | 50,000 |
| `acctdat` | 50 | 50,000 |
| `carddat` | 50 | 50,000 |
| `cardxref` | 50 | 50,000 |
| `tcatbalf` | 50 | 50,000 |
| `transact` | 300 | 300,000 |
| `pending_auth_summary` | 10 | 10,000 |
| `pending_auth_detail` | 20 | 20,000 |
| `usrsec` / `trantype` / `trancatg` / `discgrp` | 10 / 7 / 18 / 51 | 10 / 7 / 18 / 51 |
| `dailytran.txt` (350-byte ASCII) | configurable | 3,000 (default) |

## Quick Start

```bash
# 1. Run generator unit tests
python3 -m unittest discover -s modern/perf/tests -v

# 2. Generate x1000 deterministic dataset
python3 modern/perf/generate_dataset.py --scale 1000 --seed 20261214 --output-dir modern/perf/data

# 3. Load into running PostgreSQL (after Flyway migrations have run)
modern/perf/load-dataset.sh modern/perf/data

# 4. Run full online + batch k6 baseline against running carddemo-app
BASE_URL=http://localhost:8080 SCALE=1000 VUS=10 DURATION=30s modern/perf/run-baseline.sh
```

## Key Correctness Guards in k6

- **`noCookiesReset: true`**: Preserves `JSESSIONID` across VU iterations so each VU maintains its authenticated `CardDemoCommarea`.
- **No silent session bounces**: Every authenticated check asserts `nextScreen !== 'COSGN00' && nextScreen !== 'COSGN00C'` and tracks `session_bounce_count == 0`.
- **Exact business confirmation messages**:
  - `CT02` (`POST /api/transactions`): asserts HTTP 201, `messageSeverity === 'SUCCESS'`, and `message.includes('Transaction added successfully')`.
  - `CB00` (`POST /api/billpay/pay`): asserts `message.includes('Payment successful')` for positive-balance accounts (or exact `'You have nothing to pay...'` when already zeroed).
- **Paging notices**: `CCLI` and `CU00` paging boundary notices carry `messageSeverity === 'ERROR'` per COBOL parity and are checked without false failures while still rejecting `COSGN00`/`COSGN00C` bounces or 5xx responses.
