#!/usr/bin/env python3
"""GnuCOBOL (cobc -std=ibm -fsign=EBCDIC) golden-master harness for CardDemo batch programs.

Prepares isolated harness copies of copybooks/programs that need Linux-safe
adjustments (never modifying app/cpy or app/cbl):
- CUSTREC.cpy: replaces TAB characters with spaces.
- CBSTM03A.CBL: stubs out the z/OS PSA/TCB/TIOT control-block pointer walk.
- COBDATFT.cbl / MVSWAIT.cbl: COBOL stubs matching app/asm/COBDATFT.asm and MVSWAIT.asm.
- Dynamic indexed-file loaders/dumpers so flat ASCII datasets in app/data/ASCII/
  can populate GnuCOBOL ORGANIZATION IS INDEXED files and dump results back to text.
"""

from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from dataclasses import dataclass
from pathlib import Path
from typing import Mapping, Sequence

REPO_ROOT = Path(__file__).resolve().parents[2]
APP_CBL_DIR = REPO_ROOT / "app" / "cbl"
APP_CPY_DIR = REPO_ROOT / "app" / "cpy"
APP_DATA_ASCII_DIR = REPO_ROOT / "app" / "data" / "ASCII"

DEFAULT_FIXED_TIME = "2022-07-19 12:00:00"
COBC_BASE_FLAGS = ["-std=ibm", "-fsign=EBCDIC"]

COBDATFT_STUB_SOURCE = """\
       IDENTIFICATION DIVISION.
       PROGRAM-ID. COBDATFT.
       DATA DIVISION.
       LINKAGE SECTION.
       COPY CODATECN.
       PROCEDURE DIVISION USING CODATECN-REC.
           MOVE SPACES TO CODATECN-ERROR-MSG
           EVALUATE CODATECN-TYPE
             WHEN '1'
               IF CODATECN-INP-DATE(5:1) = '-' OR CODATECN-OUTTYPE = '2'
                 MOVE 'INVALID INPUT' TO CODATECN-ERROR-MSG
               ELSE
                 STRING CODATECN-INP-DATE(1:4) '-'
                        CODATECN-INP-DATE(5:2) '-'
                        CODATECN-INP-DATE(7:2)
                   DELIMITED BY SIZE INTO CODATECN-0UT-DATE
               END-IF
             WHEN '2'
               IF CODATECN-OUTTYPE = '1'
                 MOVE 'INVALID INPUT' TO CODATECN-ERROR-MSG
               ELSE
                 STRING CODATECN-INP-DATE(1:4)
                        CODATECN-INP-DATE(6:2)
                        CODATECN-INP-DATE(9:2)
                   DELIMITED BY SIZE INTO CODATECN-0UT-DATE
               END-IF
             WHEN OTHER
               MOVE 'INVALID INPUT' TO CODATECN-ERROR-MSG
           END-EVALUATE
           GOBACK.
"""

MVSWAIT_STUB_SOURCE = """\
       IDENTIFICATION DIVISION.
       PROGRAM-ID. MVSWAIT.
       DATA DIVISION.
       LINKAGE SECTION.
       01 LS-WAIT-TIME PIC 9(8) COMP.
       PROCEDURE DIVISION USING LS-WAIT-TIME.
           GOBACK.
"""


@dataclass(frozen=True)
class RunResult:
    returncode: int
    stdout: str
    stderr: str
    command: tuple[str, ...]


@dataclass(frozen=True)
class IndexedLayout:
    record_length: int
    key_offset: int  # 0-based byte offset
    key_length: int


KNOWN_INDEXED_LAYOUTS: dict[str, IndexedLayout] = {
    "ACCTFILE": IndexedLayout(record_length=300, key_offset=0, key_length=11),
    "CUSTFILE": IndexedLayout(record_length=500, key_offset=0, key_length=9),
    "CARDFILE": IndexedLayout(record_length=150, key_offset=0, key_length=16),
    "XREFFILE": IndexedLayout(record_length=50, key_offset=0, key_length=16),
    "TRANFILE": IndexedLayout(record_length=350, key_offset=0, key_length=16),
    "TCATBALF": IndexedLayout(record_length=50, key_offset=0, key_length=17),
    "DISCGRP": IndexedLayout(record_length=50, key_offset=0, key_length=16),
    "TRANTYPE": IndexedLayout(record_length=60, key_offset=0, key_length=2),
    "TRANCATG": IndexedLayout(record_length=60, key_offset=0, key_length=6),
}


def sanitize_custrec(source_text: str) -> str:
    """Replace TAB characters in CUSTREC.cpy with spaces so cobc -std=ibm parses cleanly."""
    return source_text.replace("\t", "    ")


def patch_cbstm03a_source(source_text: str) -> str:
    """Replace z/OS PSA/TCB/TIOT control block pointer walk in CBSTM03A.CBL with a safe stub."""
    pattern = re.compile(
        r"(?ms)^(\s*SET ADDRESS OF PSA-BLOCK\s+TO PSAPTR\..*?)(^\s*OPEN OUTPUT STMT-FILE HTML-FILE\.)"
    )
    stub = (
        "      *    [HARNESS] z/OS PSA/TCB/TIOT pointer walk stubbed for Linux\n"
        "           DISPLAY 'Running JCL : HARNESS  Step STEP01'.\n"
        "           DISPLAY 'DD Names from TIOT: '.\n\n"
    )
    patched, count = pattern.subn(lambda m: stub + m.group(2), source_text, count=1)
    if count != 1:
        raise RuntimeError("Failed to locate PSA/TCB/TIOT pointer walk in CBSTM03A.CBL")
    return patched


def prepare_harness_sources(build_dir: Path) -> tuple[Path, Path]:
    """Create harness copybook and COBOL patch directories under build_dir."""
    cpy_dir = build_dir / "cpy"
    cbl_dir = build_dir / "cbl"
    cpy_dir.mkdir(parents=True, exist_ok=True)
    cbl_dir.mkdir(parents=True, exist_ok=True)

    custrec_src = APP_CPY_DIR / "CUSTREC.cpy"
    if custrec_src.exists():
        (cpy_dir / "CUSTREC.cpy").write_text(
            sanitize_custrec(custrec_src.read_text(encoding="latin-1")),
            encoding="latin-1",
        )

    cbstm03a_src = APP_CBL_DIR / "CBSTM03A.CBL"
    if cbstm03a_src.exists():
        (cbl_dir / "CBSTM03A.CBL").write_text(
            patch_cbstm03a_source(cbstm03a_src.read_text(encoding="latin-1")),
            encoding="latin-1",
        )

    (cbl_dir / "COBDATFT.cbl").write_text(COBDATFT_STUB_SOURCE, encoding="ascii")
    (cbl_dir / "MVSWAIT.cbl").write_text(MVSWAIT_STUB_SOURCE, encoding="ascii")
    return cpy_dir, cbl_dir


def resolve_program_source(program_name: str, harness_cbl_dir: Path) -> Path:
    upper = program_name.upper()
    if upper == "CBSTM03A":
        patched = harness_cbl_dir / "CBSTM03A.CBL"
        if patched.exists():
            return patched
    for ext in (".cbl", ".CBL"):
        candidate = APP_CBL_DIR / f"{upper}{ext}"
        if candidate.exists():
            return candidate
    raise FileNotFoundError(f"COBOL program not found in {APP_CBL_DIR}: {program_name}")


def compile_program(
    program_name: str,
    build_dir: Path,
    syntax_only: bool = False,
    extra_flags: Sequence[str] = (),
) -> tuple[Path | None, RunResult]:
    """Compile a CardDemo batch program using GnuCOBOL."""
    cobc = shutil.which("cobc")
    if not cobc:
        raise RuntimeError("cobc (gnucobol) is not installed or not on PATH")

    cpy_dir, cbl_dir = prepare_harness_sources(build_dir)
    bin_dir = build_dir / "bin"
    bin_dir.mkdir(parents=True, exist_ok=True)

    upper = program_name.upper()
    source = resolve_program_source(upper, cbl_dir)
    sources = [str(source)]

    if not syntax_only:
        if upper == "CBACT01C":
            sources.append(str(cbl_dir / "COBDATFT.cbl"))
        elif upper == "COBSWAIT":
            sources.append(str(cbl_dir / "MVSWAIT.cbl"))
        elif upper == "CBSTM03A":
            sub = resolve_program_source("CBSTM03B", cbl_dir)
            sources.append(str(sub))

    output_bin: Path | None = None
    cmd = [cobc, *COBC_BASE_FLAGS, "-I", str(cpy_dir), "-I", str(APP_CPY_DIR), *extra_flags]
    if syntax_only:
        cmd.append("-fsyntax-only")
    else:
        output_bin = bin_dir / upper
        cmd.extend(["-x", "-o", str(output_bin)])
    cmd.extend(sources)

    proc = subprocess.run(cmd, capture_output=True, text=True, check=False)
    result = RunResult(proc.returncode, proc.stdout, proc.stderr, tuple(cmd))
    return output_bin, result


def _generate_idx_tool_source(program_id: str, layout: IndexedLayout, mode: str) -> str:
    """Generate a minimal GnuCOBOL indexed file loader (flat->indexed) or dumper (indexed->flat)."""
    pre_len = layout.key_offset
    post_len = layout.record_length - layout.key_offset - layout.key_length
    rec_fields = []
    if pre_len > 0:
        rec_fields.append(f"           05 IDX-PRE   PIC X({pre_len}).")
    rec_fields.append(f"           05 IDX-KEY   PIC X({layout.key_length}).")
    if post_len > 0:
        rec_fields.append(f"           05 IDX-POST  PIC X({post_len}).")
    fields_block = "\n".join(rec_fields)

    if mode == "load":
        body = """\
           OPEN INPUT FLAT-FILE
           OPEN OUTPUT IDX-FILE
           PERFORM UNTIL WS-EOF = 'Y'
             READ FLAT-FILE
               AT END MOVE 'Y' TO WS-EOF
               NOT AT END
                 MOVE FLAT-REC TO IDX-REC
                 WRITE IDX-REC
             END-READ
           END-PERFORM
           CLOSE FLAT-FILE IDX-FILE
           STOP RUN."""
    else:
        body = """\
           OPEN INPUT IDX-FILE
           OPEN OUTPUT FLAT-FILE
           PERFORM UNTIL WS-EOF = 'Y'
             READ IDX-FILE NEXT
               AT END MOVE 'Y' TO WS-EOF
               NOT AT END
                 MOVE IDX-REC TO FLAT-REC
                 WRITE FLAT-REC
             END-READ
           END-PERFORM
           CLOSE IDX-FILE FLAT-FILE
           STOP RUN."""

    return f"""\
       IDENTIFICATION DIVISION.
       PROGRAM-ID. {program_id}.
       ENVIRONMENT DIVISION.
       INPUT-OUTPUT SECTION.
       FILE-CONTROL.
           SELECT FLAT-FILE ASSIGN TO FLATFILE
                  ORGANIZATION IS LINE SEQUENTIAL.
           SELECT IDX-FILE ASSIGN TO IDXFILE
                  ORGANIZATION IS INDEXED
                  ACCESS MODE IS SEQUENTIAL
                  RECORD KEY IS IDX-KEY.
       DATA DIVISION.
       FILE SECTION.
       FD  FLAT-FILE.
       01  FLAT-REC PIC X({layout.record_length}).
       FD  IDX-FILE.
       01  IDX-REC.
{fields_block}
       WORKING-STORAGE SECTION.
       01  WS-EOF PIC X VALUE 'N'.
       PROCEDURE DIVISION.
{body}
"""


def _run_idx_tool(
    mode: str,
    layout: IndexedLayout,
    flat_path: Path,
    indexed_path: Path,
    build_dir: Path,
) -> None:
    cobc = shutil.which("cobc")
    if not cobc:
        raise RuntimeError("cobc is required for indexed file conversion")
    tools_dir = build_dir / "idx_tools"
    tools_dir.mkdir(parents=True, exist_ok=True)
    prog_id = f"IDX{mode.upper()}{layout.record_length}_{layout.key_offset}_{layout.key_length}"
    src_path = tools_dir / f"{prog_id}.cbl"
    bin_path = tools_dir / prog_id
    if not bin_path.exists():
        src_path.write_text(_generate_idx_tool_source(prog_id, layout, mode), encoding="ascii")
        proc = subprocess.run(
            [cobc, *COBC_BASE_FLAGS, "-x", "-o", str(bin_path), str(src_path)],
            capture_output=True,
            text=True,
            check=False,
        )
        if proc.returncode != 0:
            raise RuntimeError(f"Failed to compile {prog_id}: {proc.stderr}")

    env = os.environ.copy()
    env["DD_FLATFILE"] = str(flat_path)
    env["FLATFILE"] = str(flat_path)
    env["DD_IDXFILE"] = str(indexed_path)
    env["IDXFILE"] = str(indexed_path)
    proc = subprocess.run([str(bin_path)], env=env, capture_output=True, text=True, check=False)
    if proc.returncode != 0:
        raise RuntimeError(f"{prog_id} failed (rc={proc.returncode}): {proc.stderr}\n{proc.stdout}")


def load_indexed_file(
    flat_ascii_path: Path,
    indexed_output_path: Path,
    layout: IndexedLayout,
    build_dir: Path,
) -> None:
    """Load a line-sequential ASCII data file into a GnuCOBOL INDEXED file."""
    indexed_output_path.parent.mkdir(parents=True, exist_ok=True)
    if indexed_output_path.exists():
        indexed_output_path.unlink()
    _run_idx_tool("load", layout, flat_ascii_path, indexed_output_path, build_dir)


def dump_indexed_file(
    indexed_input_path: Path,
    flat_output_path: Path,
    layout: IndexedLayout,
    build_dir: Path,
) -> None:
    """Dump a GnuCOBOL INDEXED file to a line-sequential fixed-width text file."""
    flat_output_path.parent.mkdir(parents=True, exist_ok=True)
    _run_idx_tool("dump", layout, flat_output_path, indexed_input_path, build_dir)


def run_binary(
    binary: Path,
    dd_map: Mapping[str, Path],
    fixed_time: str = DEFAULT_FIXED_TIME,
    use_faketime: bool = True,
    cwd: Path | None = None,
) -> RunResult:
    """Execute a compiled GnuCOBOL batch binary with DD mappings and deterministic clock."""
    env = os.environ.copy()
    env["CARDDEMO_FIXED_TIME"] = fixed_time
    env["TZ"] = "UTC"
    for dd_name, path in dd_map.items():
        env[f"DD_{dd_name}"] = str(path)
        env[dd_name] = str(path)

    faketime_bin = shutil.which("faketime") if use_faketime else None
    if faketime_bin:
        cmd = [faketime_bin, "-f", f"@{fixed_time}", str(binary)]
    else:
        cmd = [str(binary)]

    proc = subprocess.run(
        cmd,
        env=env,
        cwd=str(cwd) if cwd else None,
        capture_output=True,
        text=True,
        check=False,
    )
    return RunResult(proc.returncode, proc.stdout, proc.stderr, tuple(cmd))


def convert_line_seq_to_fixed_seq(src_line_seq: Path, dst_fixed_seq: Path, record_len: int) -> int:
    """Convert a newline-delimited ASCII file into fixed-width un-delimited sequential records."""
    lines = src_line_seq.read_text(encoding="latin-1").splitlines()
    with dst_fixed_seq.open("wb") as out:
        for line in lines:
            raw = line.encode("latin-1")
            if len(raw) < record_len:
                raw = raw + b" " * (record_len - len(raw))
            else:
                raw = raw[:record_len]
            out.write(raw)
    return len(lines)


def smoke_cbact01c(work_dir: Path, fixed_time: str = DEFAULT_FIXED_TIME) -> tuple[RunResult, dict[str, Path]]:
    """Compile and run CBACT01C against app/data/ASCII/acctdata.txt."""
    build_dir = work_dir / "build"
    run_dir = work_dir / "cbact01c"
    run_dir.mkdir(parents=True, exist_ok=True)

    binary, comp = compile_program("CBACT01C", build_dir)
    if comp.returncode != 0 or binary is None:
        return comp, {}

    acct_idx = run_dir / "ACCTFILE.idx"
    load_indexed_file(
        APP_DATA_ASCII_DIR / "acctdata.txt",
        acct_idx,
        KNOWN_INDEXED_LAYOUTS["ACCTFILE"],
        build_dir,
    )

    outputs = {
        "OUTFILE": run_dir / "OUTFILE.dat",
        "ARRYFILE": run_dir / "ARRYFILE.dat",
        "VBRCFILE": run_dir / "VBRCFILE.dat",
    }
    dd_map = {"ACCTFILE": acct_idx, **outputs}
    result = run_binary(binary, dd_map, fixed_time=fixed_time, cwd=run_dir)
    return result, outputs


def smoke_cbtrn02c(work_dir: Path, fixed_time: str = DEFAULT_FIXED_TIME) -> tuple[RunResult, dict[str, Path]]:
    """Compile and run CBTRN02C against sample ASCII datasets and dump indexed outputs."""
    build_dir = work_dir / "build"
    run_dir = work_dir / "cbtrn02c"
    run_dir.mkdir(parents=True, exist_ok=True)

    binary, comp = compile_program("CBTRN02C", build_dir)
    if comp.returncode != 0 or binary is None:
        return comp, {}

    acct_idx = run_dir / "ACCTFILE.idx"
    xref_idx = run_dir / "XREFFILE.idx"
    tcat_idx = run_dir / "TCATBALF.idx"
    tran_idx = run_dir / "TRANFILE.idx"
    empty_tran = run_dir / "empty_tran.txt"
    empty_tran.write_text("", encoding="ascii")

    load_indexed_file(APP_DATA_ASCII_DIR / "acctdata.txt", acct_idx, KNOWN_INDEXED_LAYOUTS["ACCTFILE"], build_dir)
    load_indexed_file(APP_DATA_ASCII_DIR / "cardxref.txt", xref_idx, KNOWN_INDEXED_LAYOUTS["XREFFILE"], build_dir)
    load_indexed_file(APP_DATA_ASCII_DIR / "tcatbal.txt", tcat_idx, KNOWN_INDEXED_LAYOUTS["TCATBALF"], build_dir)
    load_indexed_file(empty_tran, tran_idx, KNOWN_INDEXED_LAYOUTS["TRANFILE"], build_dir)

    dalytran_seq = run_dir / "DALYTRAN.seq"
    convert_line_seq_to_fixed_seq(APP_DATA_ASCII_DIR / "dailytran.txt", dalytran_seq, 350)

    dalyrejs = run_dir / "DALYREJS.seq"
    dd_map = {
        "DALYTRAN": dalytran_seq,
        "TRANFILE": tran_idx,
        "XREFFILE": xref_idx,
        "DALYREJS": dalyrejs,
        "ACCTFILE": acct_idx,
        "TCATBALF": tcat_idx,
    }
    result = run_binary(binary, dd_map, fixed_time=fixed_time, cwd=run_dir)
    # CBTRN02C returns RC=0 (no rejects) or RC=4 (completed with rejected transactions)
    if result.returncode not in (0, 4):
        return result, {}

    outputs = {
        "DALYREJS": dalyrejs,
        "TRANFILE_TXT": run_dir / "TRANFILE.txt",
        "ACCTFILE_TXT": run_dir / "ACCTFILE.txt",
        "TCATBALF_TXT": run_dir / "TCATBALF.txt",
    }
    dump_indexed_file(tran_idx, outputs["TRANFILE_TXT"], KNOWN_INDEXED_LAYOUTS["TRANFILE"], build_dir)
    dump_indexed_file(acct_idx, outputs["ACCTFILE_TXT"], KNOWN_INDEXED_LAYOUTS["ACCTFILE"], build_dir)
    dump_indexed_file(tcat_idx, outputs["TCATBALF_TXT"], KNOWN_INDEXED_LAYOUTS["TCATBALF"], build_dir)
    return result, outputs


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="CardDemo GnuCOBOL golden-master harness.")
    sub = parser.add_subparsers(dest="command", required=True)

    p_compile = sub.add_parser("compile", help="Compile or syntax-check a batch COBOL program")
    p_compile.add_argument("program", help="COBOL program name (e.g. CBACT01C, CBTRN02C, CBSTM03A)")
    p_compile.add_argument("--syntax-only", action="store_true", help="Run cobc -fsyntax-only")
    p_compile.add_argument("--build-dir", type=Path, default=None, help="Output build directory")

    p_smoke = sub.add_parser("smoke", help="Run smoke compile + execution on CBACT01C and CBTRN02C")
    p_smoke.add_argument(
        "--programs",
        nargs="+",
        default=["CBACT01C", "CBTRN02C"],
        help="Programs to smoke-test",
    )
    p_smoke.add_argument("--fixed-time", default=DEFAULT_FIXED_TIME, help="faketime timestamp")
    p_smoke.add_argument("--work-dir", type=Path, default=None, help="Working directory (temp if omitted)")

    args = parser.parse_args(list(argv) if argv is not None else None)

    if args.command == "compile":
        with tempfile.TemporaryDirectory(prefix="carddemo-golden-") as tmp:
            bdir = args.build_dir or Path(tmp)
            binary, res = compile_program(args.program, bdir, syntax_only=args.syntax_only)
            if res.stdout:
                print(res.stdout)
            if res.stderr:
                print(res.stderr, file=sys.stderr)
            if res.returncode == 0:
                target = "syntax OK" if args.syntax_only else f"built {binary}"
                print(f"OK [{args.program.upper()}]: {target}")
            return res.returncode

    if args.command == "smoke":
        tmp_ctx = tempfile.TemporaryDirectory(prefix="carddemo-golden-smoke-") if args.work_dir is None else None
        work_dir = args.work_dir if args.work_dir is not None else Path(tmp_ctx.name)
        try:
            overall_rc = 0
            for prog in args.programs:
                upper = prog.upper()
                if upper == "CBACT01C":
                    res, outs = smoke_cbact01c(work_dir, fixed_time=args.fixed_time)
                    ok = res.returncode == 0
                elif upper == "CBTRN02C":
                    res, outs = smoke_cbtrn02c(work_dir, fixed_time=args.fixed_time)
                    ok = res.returncode in (0, 4)
                else:
                    print(f"Unsupported smoke program: {prog}", file=sys.stderr)
                    return 2
                status = f"PASS (rc={res.returncode})" if ok else f"FAIL (rc={res.returncode})"
                print(f"[{upper}] {status}")
                if not ok:
                    overall_rc = res.returncode
                    if res.stderr:
                        print(res.stderr, file=sys.stderr)
                    if res.stdout:
                        print(res.stdout, file=sys.stderr)
                else:
                    for name, path in outs.items():
                        size = path.stat().st_size if path.exists() else 0
                        print(f"  {name}: {size} bytes")
            return overall_rc
        finally:
            if tmp_ctx is not None:
                tmp_ctx.cleanup()

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
