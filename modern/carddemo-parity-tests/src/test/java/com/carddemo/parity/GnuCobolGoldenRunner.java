package com.carddemo.parity;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Executes live GnuCOBOL ({@code cobc -std=ibm -fsign=EBCDIC}) + {@code faketime} golden-master runs
 * using {@code tools/golden/golden.py} for the full CardDemo batch cycle:
 * {@code CBTRN02C (POSTTRAN) -> CBACT04C (INTCALC) -> CBSTM03A/B (CREASTMT) -> CBTRN03C (TRANREPT)}
 * as well as {@code CBACT01C (READACCT)}.
 */
final class GnuCobolGoldenRunner {

    private static final List<Path> STANDARD_BIN_DIRS = List.of(
            Path.of("/usr/bin"),
            Path.of("/usr/local/bin"),
            Path.of("/bin"),
            Path.of("/opt/homebrew/bin")
    );

    private GnuCobolGoldenRunner() {
    }

    record FullBatchGoldenOutputs(
            int cbtrn02cReturnCode,
            Path dalyrejsSeq,
            Path postTranFileTxt,
            Path postAcctFileTxt,
            Path postTcatBalFileTxt,
            Path intcalcTransactSeq,
            Path intcalcAcctFileTxt,
            Path combinedSortedTranTxt,
            Path stmtTxtFile,
            Path stmtHtmlFile,
            Path tranReptSeq
    ) {
    }

    static boolean isLiveGnuCobolAvailable() {
        return isExecutableOnPath("cobc")
                && isExecutableOnPath("faketime")
                && isExecutableOnPath("python3");
    }

    static Path locateRepoRoot() {
        Path cur = Path.of("").toAbsolutePath();
        while (cur != null) {
            if (Files.exists(cur.resolve("tools/golden/golden.py"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        throw new IllegalStateException("Could not locate repository root containing tools/golden/golden.py");
    }

    static List<String> readFixedWidthRecords(Path path, int recordWidth) throws IOException {
        byte[] all = Files.readAllBytes(path);
        List<String> records = new ArrayList<>();
        for (int offset = 0; offset + recordWidth <= all.length; offset += recordWidth) {
            records.add(new String(all, offset, recordWidth, StandardCharsets.ISO_8859_1));
        }
        return records;
    }

    /**
     * Runs the complete GnuCOBOL batch chain on {@code app/data/ASCII/} under {@code faketime}:
     * {@code CBTRN02C -> CBACT04C -> CBSTM03A/B -> CBTRN03C}.
     */
    static FullBatchGoldenOutputs runFullBatchCycle(Path repoRoot, Path workDir, String fixedTime, String parmDate)
            throws IOException, InterruptedException {
        Files.createDirectories(workDir);

        String pyScript = """
                import os
                import subprocess
                import sys
                from pathlib import Path

                repo = Path(sys.argv[1])
                work = Path(sys.argv[2])
                fixed_time = sys.argv[3]
                parm_date = sys.argv[4]
                sys.path.insert(0, str(repo / "tools" / "golden"))
                import golden

                bdir = work / "build"

                # 1. CBTRN02C (POSTTRAN)
                res2, outs2 = golden.smoke_cbtrn02c(work, fixed_time=fixed_time)
                assert res2.returncode in (0, 4), f"CBTRN02C rc={res2.returncode} stderr={res2.stderr}"
                (work / "cbtrn02c_rc.txt").write_text(str(res2.returncode), encoding="ascii")

                # 2. CBACT04C (INTCALC) via wrapper passing EXTERNAL-PARMS + XREFFILE alt-key loader
                cpy_dir, _ = golden.prepare_harness_sources(bdir)
                wrapper_src = bdir / "cbl" / "CBACT04W.cbl"
                wrapper_src.write_text(
                    "       IDENTIFICATION DIVISION.\\n"
                    "       PROGRAM-ID. CBACT04W.\\n"
                    "       DATA DIVISION.\\n"
                    "       WORKING-STORAGE SECTION.\\n"
                    "       01 WS-EXTERNAL-PARMS.\\n"
                    "          05 WS-PARM-LENGTH PIC S9(04) COMP VALUE 10.\\n"
                    f"          05 WS-PARM-DATE   PIC X(10) VALUE '{parm_date}'.\\n"
                    "       PROCEDURE DIVISION.\\n"
                    "           CALL 'CBACT04C' USING WS-EXTERNAL-PARMS\\n"
                    "           STOP RUN.\\n",
                    encoding="ascii",
                )
                bin4 = bdir / "bin" / "CBACT04W"
                comp4 = subprocess.run(
                    ["cobc", *golden.COBC_BASE_FLAGS, "-I", str(cpy_dir), "-I", str(golden.APP_CPY_DIR),
                     "-x", "-o", str(bin4), str(wrapper_src), str(golden.APP_CBL_DIR / "CBACT04C.cbl")],
                    capture_output=True, text=True, check=False,
                )
                assert comp4.returncode == 0, f"CBACT04C compile failed: {comp4.stderr}"

                xref_loader_src = bdir / "cbl" / "LOADXREF.cbl"
                xref_loader_src.write_text(
                    "       IDENTIFICATION DIVISION.\\n"
                    "       PROGRAM-ID. LOADXREF.\\n"
                    "       ENVIRONMENT DIVISION.\\n"
                    "       INPUT-OUTPUT SECTION.\\n"
                    "       FILE-CONTROL.\\n"
                    "           SELECT FLAT-FILE ASSIGN TO FLATFILE\\n"
                    "                  ORGANIZATION IS LINE SEQUENTIAL.\\n"
                    "           SELECT IDX-FILE ASSIGN TO IDXFILE\\n"
                    "                  ORGANIZATION IS INDEXED\\n"
                    "                  ACCESS MODE IS SEQUENTIAL\\n"
                    "                  RECORD KEY IS IDX-CARD\\n"
                    "                  ALTERNATE RECORD KEY IS IDX-ACCT.\\n"
                    "       DATA DIVISION.\\n"
                    "       FILE SECTION.\\n"
                    "       FD  FLAT-FILE.\\n"
                    "       01  FLAT-REC PIC X(50).\\n"
                    "       FD  IDX-FILE.\\n"
                    "       01  IDX-REC.\\n"
                    "           05 IDX-CARD PIC X(16).\\n"
                    "           05 IDX-CUST PIC X(09).\\n"
                    "           05 IDX-ACCT PIC X(11).\\n"
                    "           05 IDX-REST PIC X(14).\\n"
                    "       WORKING-STORAGE SECTION.\\n"
                    "       01  WS-EOF PIC X VALUE 'N'.\\n"
                    "       PROCEDURE DIVISION.\\n"
                    "           OPEN INPUT FLAT-FILE\\n"
                    "           OPEN OUTPUT IDX-FILE\\n"
                    "           PERFORM UNTIL WS-EOF = 'Y'\\n"
                    "             READ FLAT-FILE\\n"
                    "               AT END MOVE 'Y' TO WS-EOF\\n"
                    "               NOT AT END\\n"
                    "                 MOVE FLAT-REC TO IDX-REC\\n"
                    "                 WRITE IDX-REC\\n"
                    "             END-READ\\n"
                    "           END-PERFORM\\n"
                    "           CLOSE FLAT-FILE IDX-FILE\\n"
                    "           STOP RUN.\\n",
                    encoding="ascii",
                )
                xref_loader_bin = bdir / "bin" / "LOADXREF"
                comp_xl = subprocess.run(
                    ["cobc", *golden.COBC_BASE_FLAGS, "-x", "-o", str(xref_loader_bin), str(xref_loader_src)],
                    capture_output=True, text=True, check=False,
                )
                assert comp_xl.returncode == 0, f"LOADXREF compile failed: {comp_xl.stderr}"

                r4 = work / "cbact04c"
                r4.mkdir(parents=True, exist_ok=True)
                tcat_idx = r4 / "TCATBALF.idx"
                acct_idx = r4 / "ACCTFILE.idx"
                disc_idx = r4 / "DISCGRP.idx"
                xref_idx = r4 / "XREFFILE.idx"
                intcalc_transact = r4 / "TRANSACT.seq"

                golden.load_indexed_file(outs2["TCATBALF_TXT"], tcat_idx, golden.KNOWN_INDEXED_LAYOUTS["TCATBALF"], bdir)
                golden.load_indexed_file(outs2["ACCTFILE_TXT"], acct_idx, golden.KNOWN_INDEXED_LAYOUTS["ACCTFILE"], bdir)
                golden.load_indexed_file(golden.APP_DATA_ASCII_DIR / "discgrp.txt", disc_idx, golden.KNOWN_INDEXED_LAYOUTS["DISCGRP"], bdir)
                env = os.environ.copy()
                env["DD_FLATFILE"] = str(golden.APP_DATA_ASCII_DIR / "cardxref.txt")
                env["DD_IDXFILE"] = str(xref_idx)
                xl_run = subprocess.run([str(xref_loader_bin)], env=env, capture_output=True, text=True, check=False)
                assert xl_run.returncode == 0, f"LOADXREF failed: {xl_run.stderr}"

                res4 = golden.run_binary(
                    bin4,
                    {
                        "TCATBALF": tcat_idx,
                        "XREFFILE": xref_idx,
                        "DISCGRP": disc_idx,
                        "ACCTFILE": acct_idx,
                        "TRANSACT": intcalc_transact,
                    },
                    fixed_time=fixed_time,
                    cwd=r4,
                )
                assert res4.returncode == 0, f"CBACT04C failed rc={res4.returncode}: {res4.stdout} {res4.stderr}"
                intcalc_acct_txt = r4 / "ACCTFILE.txt"
                golden.dump_indexed_file(acct_idx, intcalc_acct_txt, golden.KNOWN_INDEXED_LAYOUTS["ACCTFILE"], bdir)

                # Combine posted transactions (262) + interest transactions (50) = 312
                posted_lines = outs2["TRANFILE_TXT"].read_text(encoding="latin-1").splitlines()
                raw_int = intcalc_transact.read_bytes()
                int_lines = [raw_int[i:i+350].decode("latin-1") for i in range(0, len(raw_int), 350)]
                all_trans = posted_lines + int_lines
                combined_sorted = sorted(all_trans, key=lambda l: l[0:16])
                combined_txt = work / "COMBINED_TRAN.txt"
                combined_txt.write_text("\\n".join(combined_sorted) + "\\n", encoding="latin-1")

                # 3. CBSTM03A + CBSTM03B (CREASTMT)
                bin_stmt, comp_stmt = golden.compile_program("CBSTM03A", bdir)
                assert comp_stmt.returncode == 0 and bin_stmt is not None, f"CBSTM03A compile failed: {comp_stmt.stderr}"

                r_stmt = work / "cbstm03a"
                r_stmt.mkdir(parents=True, exist_ok=True)
                # CREASTMT.JCL STEP010 reformats TRANSACT -> TRNX (cardNum@0:16, tranId@16:16, rest)
                def to_trnx(rec):
                    card = rec[262:278]
                    tid = rec[0:16]
                    mid = rec[16:262]
                    tail = rec[278:350]
                    return (card + tid + mid + tail)[:350]

                trnx_lines = sorted((to_trnx(r) for r in combined_sorted), key=lambda l: l[0:32])
                trnx_txt = r_stmt / "trnx.txt"
                trnx_txt.write_text("\\n".join(trnx_lines) + "\\n", encoding="latin-1")

                cust_idx = r_stmt / "CUSTFILE.idx"
                stmt_acct_idx = r_stmt / "ACCTFILE.idx"
                stmt_xref_idx = r_stmt / "XREFFILE.idx"
                trnx_idx = r_stmt / "TRNXFILE.idx"
                golden.load_indexed_file(golden.APP_DATA_ASCII_DIR / "custdata.txt", cust_idx, golden.KNOWN_INDEXED_LAYOUTS["CUSTFILE"], bdir)
                golden.load_indexed_file(intcalc_acct_txt, stmt_acct_idx, golden.KNOWN_INDEXED_LAYOUTS["ACCTFILE"], bdir)
                golden.load_indexed_file(golden.APP_DATA_ASCII_DIR / "cardxref.txt", stmt_xref_idx, golden.KNOWN_INDEXED_LAYOUTS["XREFFILE"], bdir)
                golden.load_indexed_file(trnx_txt, trnx_idx, golden.IndexedLayout(record_length=350, key_offset=0, key_length=32), bdir)

                stmt_out = r_stmt / "STMTFILE.dat"
                html_out = r_stmt / "HTMLFILE.dat"
                res_stmt = golden.run_binary(
                    bin_stmt,
                    {
                        "CUSTFILE": cust_idx,
                        "ACCTFILE": stmt_acct_idx,
                        "XREFFILE": stmt_xref_idx,
                        "TRNXFILE": trnx_idx,
                        "STMTFILE": stmt_out,
                        "HTMLFILE": html_out,
                    },
                    fixed_time=fixed_time,
                    cwd=r_stmt,
                )
                assert res_stmt.returncode == 0, f"CBSTM03A failed rc={res_stmt.returncode}: {res_stmt.stdout} {res_stmt.stderr}"

                # 4. CBTRN03C (TRANREPT) on combined transactions sorted by card number
                bin3, comp3 = golden.compile_program("CBTRN03C", bdir)
                assert comp3.returncode == 0 and bin3 is not None, f"CBTRN03C compile failed: {comp3.stderr}"

                r3 = work / "cbtrn03c"
                r3.mkdir(parents=True, exist_ok=True)
                sorted_by_card = sorted(combined_sorted, key=lambda l: l[262:278])
                sorted_txt = r3 / "sorted_tran.txt"
                sorted_txt.write_text("\\n".join(sorted_by_card) + "\\n", encoding="latin-1")
                tran_seq = r3 / "TRANFILE.seq"
                golden.convert_line_seq_to_fixed_seq(sorted_txt, tran_seq, 350)

                r3_xref = r3 / "CARDXREF.idx"
                r3_ttype = r3 / "TRANTYPE.idx"
                r3_tcatg = r3 / "TRANCATG.idx"
                golden.load_indexed_file(golden.APP_DATA_ASCII_DIR / "cardxref.txt", r3_xref, golden.KNOWN_INDEXED_LAYOUTS["XREFFILE"], bdir)
                golden.load_indexed_file(golden.APP_DATA_ASCII_DIR / "trantype.txt", r3_ttype, golden.KNOWN_INDEXED_LAYOUTS["TRANTYPE"], bdir)
                golden.load_indexed_file(golden.APP_DATA_ASCII_DIR / "trancatg.txt", r3_tcatg, golden.KNOWN_INDEXED_LAYOUTS["TRANCATG"], bdir)

                dateparm_txt = r3 / "dateparm.txt"
                dateparm_txt.write_text("2022-01-01 2022-12-31\\n", encoding="ascii")
                dateparm_seq = r3 / "DATEPARM.seq"
                golden.convert_line_seq_to_fixed_seq(dateparm_txt, dateparm_seq, 80)

                rept_seq = r3 / "TRANREPT.seq"
                res3 = golden.run_binary(
                    bin3,
                    {
                        "TRANFILE": tran_seq,
                        "CARDXREF": r3_xref,
                        "TRANTYPE": r3_ttype,
                        "TRANCATG": r3_tcatg,
                        "DATEPARM": dateparm_seq,
                        "TRANREPT": rept_seq,
                    },
                    fixed_time=fixed_time,
                    cwd=r3,
                )
                assert res3.returncode == 0, f"CBTRN03C failed rc={res3.returncode}: {res3.stdout} {res3.stderr}"
                """;

        Path python3 = resolveExecutable("python3")
                .orElseThrow(() -> new IllegalStateException("python3 executable not found in standard bin directories"));
        Process proc = new ProcessBuilder(
                python3.toString(), "-c", pyScript,
                repoRoot.toString(), workDir.toString(), fixedTime, parmDate)
                .redirectErrorStream(true)
                .start();
        String output = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int rc = proc.waitFor();
        if (rc != 0) {
            throw new IllegalStateException("GnuCOBOL full batch golden runner failed (rc=" + rc + "):\n" + output);
        }

        int cbtrn02cRc = Integer.parseInt(Files.readString(workDir.resolve("cbtrn02c_rc.txt")).trim());
        return new FullBatchGoldenOutputs(
                cbtrn02cRc,
                workDir.resolve("cbtrn02c/DALYREJS.seq"),
                workDir.resolve("cbtrn02c/TRANFILE.txt"),
                workDir.resolve("cbtrn02c/ACCTFILE.txt"),
                workDir.resolve("cbtrn02c/TCATBALF.txt"),
                workDir.resolve("cbact04c/TRANSACT.seq"),
                workDir.resolve("cbact04c/ACCTFILE.txt"),
                workDir.resolve("COMBINED_TRAN.txt"),
                workDir.resolve("cbstm03a/STMTFILE.dat"),
                workDir.resolve("cbstm03a/HTMLFILE.dat"),
                workDir.resolve("cbtrn03c/TRANREPT.seq")
        );
    }

    static Path runCbact01c(Path repoRoot, Path workDir, String fixedTime) throws IOException, InterruptedException {
        Files.createDirectories(workDir);
        String pyScript = """
                import sys
                from pathlib import Path
                repo = Path(sys.argv[1])
                work = Path(sys.argv[2])
                fixed_time = sys.argv[3]
                sys.path.insert(0, str(repo / "tools" / "golden"))
                import golden
                res, outs = golden.smoke_cbact01c(work, fixed_time=fixed_time)
                assert res.returncode == 0, f"CBACT01C rc={res.returncode} stderr={res.stderr}"
                """;
        Path python3 = resolveExecutable("python3")
                .orElseThrow(() -> new IllegalStateException("python3 executable not found in standard bin directories"));
        Process proc = new ProcessBuilder(
                python3.toString(), "-c", pyScript, repoRoot.toString(), workDir.toString(), fixedTime)
                .redirectErrorStream(true)
                .start();
        String output = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int rc = proc.waitFor();
        if (rc != 0) {
            throw new IllegalStateException("GnuCOBOL CBACT01C runner failed (rc=" + rc + "):\n" + output);
        }
        return workDir.resolve("cbact01c");
    }

    private static boolean isExecutableOnPath(String binary) {
        return resolveExecutable(binary).isPresent();
    }

    private static Optional<Path> resolveExecutable(String binary) {
        for (Path dir : STANDARD_BIN_DIRS) {
            Path candidate = dir.resolve(binary);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }
}
