# CardDemo GnuCOBOL Golden-Master Harness

Automated COBOL-vs-Java batch parity tooling using GnuCOBOL (`cobc -std=ibm -fsign=EBCDIC`) and `faketime`.

## Prerequisites

```bash
sudo apt-get update && sudo apt-get install -y gnucobol faketime
```

## Components

- `tools/golden/golden.py`:
  - Compiles CardDemo batch COBOL programs with `cobc -std=ibm -fsign=EBCDIC` so z/OS EBCDIC zoned-decimal overpunch signs (`{`, `A-I`, `}`, `J-R`) are interpreted accurately.
  - Prepares isolated harness copies (never mutating `app/cpy/` or `app/cbl/`):
    - `CUSTREC.cpy`: replaces TAB characters with spaces.
    - `CBSTM03A.CBL`: stubs out the z/OS PSA/TCB/TIOT control-block pointer walk so statement generation runs safely on Linux.
    - `COBDATFT.cbl` & `MVSWAIT.cbl`: COBOL stubs matching `app/asm/COBDATFT.asm` and `app/asm/MVSWAIT.asm`.
  - Loads flat ASCII sample datasets (`app/data/ASCII/*.txt`) into GnuCOBOL `ORGANIZATION IS INDEXED` files and dumps indexed outputs back to fixed-width text.
  - Executes compiled binaries under `faketime -f "@<YYYY-MM-DD HH:MM:SS>"` with `TZ=UTC` and `CARDDEMO_FIXED_TIME` for deterministic business timestamps.
- `tools/golden/compare.py`:
  - Fixed-width and numeric-by-value comparator that normalizes z/OS EBCDIC overpunch characters (`{`/`A-I` positive, `}`/`J-R` negative) against GnuCOBOL/Java plain signed digits.
- `tools/golden/test_golden.py`:
  - Unit tests for `compare.py` and `golden.py`, plus live GnuCOBOL smoke checks when `cobc` is available.

## Usage

### Syntax-check or compile a batch program

```bash
python3 tools/golden/golden.py compile CBSTM03A --syntax-only
python3 tools/golden/golden.py compile CBACT01C
```

### Run end-to-end GnuCOBOL smoke tests (`CBACT01C` and `CBTRN02C`)

```bash
python3 tools/golden/golden.py smoke --fixed-time "2022-07-19 12:00:00"
```

### Compare golden vs Java output

```bash
python3 tools/golden/compare.py expected.txt actual.txt --schema schema.json
```

### Run harness test suite

```bash
python3 -m unittest discover -s tools/golden -v
```
