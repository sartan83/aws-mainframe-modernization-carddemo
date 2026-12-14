package com.carddemo.batch.posting;

import com.carddemo.batch.posting.io.FixedWidthRecordIo;
import com.carddemo.batch.posting.model.PostTranResult;
import com.carddemo.batch.posting.model.TranReptResult;
import com.carddemo.batch.posting.service.DailyTransactionPostingService;
import com.carddemo.batch.posting.service.TransactionReportService;
import com.carddemo.common.CardDemoClock;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.TransactionCategoryBalanceRecordCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.codec.TransactionReportRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.entity.TransactionEntity;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Live GnuCOBOL golden-master parity tests for {@code CBTRN02C} ({@code POSTTRAN})
 * and {@code CBTRN03C} ({@code TRANREPT}) using {@code tools/golden/golden.py}.
 */
class GnuCobolGoldenParityTest {

    private static final String FIXED_TIME_STR = "2022-07-19 12:00:00";
    private static final CardDemoClock FIXED_CLOCK =
            CardDemoClock.fixed(LocalDateTime.of(2022, 7, 19, 12, 0, 0), ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    @Test
    void cbtrn02cAndCbtrn03cMatchGnuCobolGoldenOutputs() throws Exception {
        Assumptions.assumeTrue(isExecutableOnPath("cobc"), "cobc (gnucobol) not installed");
        Assumptions.assumeTrue(isExecutableOnPath("faketime"), "faketime not installed");
        Assumptions.assumeTrue(isExecutableOnPath("python3"), "python3 not installed");

        Path repoRoot = findRepoRoot();
        Path asciiDir = repoRoot.resolve("app/data/ASCII");
        Path cobolWorkDir = tempDir.resolve("cobol");
        Path javaWorkDir = tempDir.resolve("java");
        Files.createDirectories(cobolWorkDir);
        Files.createDirectories(javaWorkDir);

        // 1. Run GnuCOBOL CBTRN02C + CBTRN03C via tools/golden/golden.py
        String pyScript = """
                import sys
                from pathlib import Path
                repo = Path(sys.argv[1])
                work = Path(sys.argv[2])
                fixed_time = sys.argv[3]
                sys.path.insert(0, str(repo / "tools" / "golden"))
                import golden

                res2, outs2 = golden.smoke_cbtrn02c(work, fixed_time=fixed_time)
                assert res2.returncode == 4, f"CBTRN02C rc={res2.returncode} stderr={res2.stderr}"

                bdir = work / "build"
                bin3, comp3 = golden.compile_program("CBTRN03C", bdir)
                assert comp3.returncode == 0, f"CBTRN03C compile failed: {comp3.stderr}"

                r3 = work / "cbtrn03c"
                r3.mkdir(parents=True, exist_ok=True)
                trans = outs2["TRANFILE_TXT"].read_text(encoding="latin-1").splitlines()
                sorted_trans = sorted(trans, key=lambda l: l[262:278])
                sorted_txt = r3 / "sorted_tran.txt"
                sorted_txt.write_text("\\n".join(sorted_trans) + "\\n", encoding="latin-1")
                tran_seq = r3 / "TRANFILE.seq"
                golden.convert_line_seq_to_fixed_seq(sorted_txt, tran_seq, 350)

                xref_idx = r3 / "CARDXREF.idx"
                ttype_idx = r3 / "TRANTYPE.idx"
                tcatg_idx = r3 / "TRANCATG.idx"
                golden.load_indexed_file(golden.APP_DATA_ASCII_DIR / "cardxref.txt", xref_idx, golden.KNOWN_INDEXED_LAYOUTS["XREFFILE"], bdir)
                golden.load_indexed_file(golden.APP_DATA_ASCII_DIR / "trantype.txt", ttype_idx, golden.KNOWN_INDEXED_LAYOUTS["TRANTYPE"], bdir)
                golden.load_indexed_file(golden.APP_DATA_ASCII_DIR / "trancatg.txt", tcatg_idx, golden.KNOWN_INDEXED_LAYOUTS["TRANCATG"], bdir)

                dateparm_txt = r3 / "dateparm.txt"
                dateparm_txt.write_text("2022-01-01 2022-12-31\\n", encoding="ascii")
                dateparm_seq = r3 / "DATEPARM.seq"
                golden.convert_line_seq_to_fixed_seq(dateparm_txt, dateparm_seq, 80)

                rept_seq = r3 / "TRANREPT.seq"
                res3 = golden.run_binary(
                    bin3,
                    {
                        "TRANFILE": tran_seq,
                        "CARDXREF": xref_idx,
                        "TRANTYPE": ttype_idx,
                        "TRANCATG": tcatg_idx,
                        "DATEPARM": dateparm_seq,
                        "TRANREPT": rept_seq,
                    },
                    fixed_time=fixed_time,
                    cwd=r3,
                )
                assert res3.returncode == 0, f"CBTRN03C rc={res3.returncode} stderr={res3.stderr}"
                """;

        Process proc = new ProcessBuilder(
                "python3", "-c", pyScript, repoRoot.toString(), cobolWorkDir.toString(), FIXED_TIME_STR)
                .redirectErrorStream(true)
                .start();
        String procOutput = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int exit = proc.waitFor();
        assertEquals(0, exit, "GnuCOBOL golden harness failed:\n" + procOutput);

        // 2. Run Java CBTRN02C (file mode) on exact same ASCII datasets
        Path javaTranOut = javaWorkDir.resolve("TRANFILE.txt");
        Path javaRejsOut = javaWorkDir.resolve("DALYREJS.seq");
        Path javaAcctOut = javaWorkDir.resolve("ACCTFILE.txt");
        Path javaTcatOut = javaWorkDir.resolve("TCATBALF.txt");

        PostTranResult postResult = DailyTransactionPostingService.postDailyTransactionsFileMode(
                asciiDir.resolve("dailytran.txt"),
                asciiDir.resolve("cardxref.txt"),
                asciiDir.resolve("acctdata.txt"),
                asciiDir.resolve("tcatbal.txt"),
                javaTranOut,
                javaRejsOut,
                javaAcctOut,
                javaTcatOut,
                FIXED_CLOCK);

        assertEquals(300, postResult.processedCount());
        assertEquals(262, postResult.postedCount());
        assertEquals(38, postResult.rejectedCount());
        assertEquals(4, postResult.returnCode());

        // 2a. Verify DALYREJS byte-for-byte
        Path cobolRejs = cobolWorkDir.resolve("cbtrn02c/DALYREJS.seq");
        assertArrayEquals(Files.readAllBytes(cobolRejs), Files.readAllBytes(javaRejsOut), "DALYREJS byte-for-byte mismatch");

        // 2b. Verify TRANFILE record-by-record & numeric-by-value
        List<String> cobolTrans = FixedWidthRecordIo.readRecords(
                cobolWorkDir.resolve("cbtrn02c/TRANFILE.txt"), TransactionRecordCodec.RECORD_LENGTH);
        List<String> javaTrans = FixedWidthRecordIo.readRecords(javaTranOut, TransactionRecordCodec.RECORD_LENGTH);
        assertEquals(cobolTrans.size(), javaTrans.size());
        for (int i = 0; i < cobolTrans.size(); i++) {
            TransactionEntity expected = TransactionRecordCodec.parseAscii(cobolTrans.get(i));
            TransactionEntity actual = TransactionRecordCodec.parseAscii(javaTrans.get(i));
            assertEquals(expected.getTranId(), actual.getTranId(), "tranId mismatch at " + i);
            assertEquals(expected.getTranTypeCd(), actual.getTranTypeCd(), "tranTypeCd mismatch at " + i);
            assertEquals(expected.getTranCatCd(), actual.getTranCatCd(), "tranCatCd mismatch at " + i);
            assertEquals(expected.getTranSource(), actual.getTranSource(), "tranSource mismatch at " + i);
            assertEquals(expected.getTranDesc(), actual.getTranDesc(), "tranDesc mismatch at " + i);
            assertEquals(0, expected.getTranAmt().compareTo(actual.getTranAmt()), "tranAmt mismatch at " + i);
            assertEquals(expected.getTranCardNum(), actual.getTranCardNum(), "tranCardNum mismatch at " + i);
            assertEquals(expected.getTranOrigTs(), actual.getTranOrigTs(), "tranOrigTs mismatch at " + i);
            assertEquals("2022-07-19-12.00.00.000000", actual.getTranProcTs(), "Java tranProcTs mismatch at " + i);
            assertEquals(
                    expected.getTranProcTs().substring(0, 19),
                    actual.getTranProcTs().substring(0, 19),
                    "tranProcTs second-level mismatch at " + i);
            assertTrue(
                    expected.getTranProcTs().endsWith("0000"),
                    "COBOL DB2 tranProcTs suffix mismatch at " + i + ": " + expected.getTranProcTs());
        }

        // 2c. Verify ACCTFILE record-by-record & numeric-by-value
        List<String> cobolAccts = FixedWidthRecordIo.readRecords(
                cobolWorkDir.resolve("cbtrn02c/ACCTFILE.txt"), AccountRecordCodec.RECORD_LENGTH);
        List<String> javaAccts = FixedWidthRecordIo.readRecords(javaAcctOut, AccountRecordCodec.RECORD_LENGTH);
        assertEquals(cobolAccts.size(), javaAccts.size());
        for (int i = 0; i < cobolAccts.size(); i++) {
            AccountEntity expected = AccountRecordCodec.parseAscii(cobolAccts.get(i));
            AccountEntity actual = AccountRecordCodec.parseAscii(javaAccts.get(i));
            assertEquals(expected.getAcctId(), actual.getAcctId(), "acctId mismatch at " + i);
            assertEquals(0, expected.getCurrBal().compareTo(actual.getCurrBal()), "currBal mismatch at acct " + expected.getAcctId());
            assertEquals(0, expected.getCurrCycCredit().compareTo(actual.getCurrCycCredit()), "currCycCredit mismatch at acct " + expected.getAcctId());
            assertEquals(0, expected.getCurrCycDebit().compareTo(actual.getCurrCycDebit()), "currCycDebit mismatch at acct " + expected.getAcctId());
        }

        // 2d. Verify TCATBALF record-by-record & numeric-by-value
        List<String> cobolTcats = FixedWidthRecordIo.readRecords(
                cobolWorkDir.resolve("cbtrn02c/TCATBALF.txt"), TransactionCategoryBalanceRecordCodec.RECORD_LENGTH);
        List<String> javaTcats = FixedWidthRecordIo.readRecords(javaTcatOut, TransactionCategoryBalanceRecordCodec.RECORD_LENGTH);
        assertEquals(cobolTcats.size(), javaTcats.size());
        for (int i = 0; i < cobolTcats.size(); i++) {
            TransactionCategoryBalanceEntity expected = TransactionCategoryBalanceRecordCodec.parseAscii(cobolTcats.get(i));
            TransactionCategoryBalanceEntity actual = TransactionCategoryBalanceRecordCodec.parseAscii(javaTcats.get(i));
            assertEquals(expected.getAcctId(), actual.getAcctId(), "tcat acctId mismatch at " + i);
            assertEquals(expected.getTranTypeCd(), actual.getTranTypeCd(), "tcat tranTypeCd mismatch at " + i);
            assertEquals(expected.getTranCatCd(), actual.getTranCatCd(), "tcat tranCatCd mismatch at " + i);
            assertEquals(0, expected.getTranCatBal().compareTo(actual.getTranCatBal()), "tcat bal mismatch at " + i);
        }

        // 3. Run Java CBTRN03C (file mode) on exact same sorted TRANFILE + DATEPARM
        Path javaReptOut = javaWorkDir.resolve("TRANREPT.seq");
        TranReptResult reptResult = TransactionReportService.generateReportFileMode(
                cobolWorkDir.resolve("cbtrn03c/TRANFILE.seq"),
                asciiDir.resolve("cardxref.txt"),
                asciiDir.resolve("trantype.txt"),
                asciiDir.resolve("trancatg.txt"),
                cobolWorkDir.resolve("cbtrn03c/DATEPARM.seq"),
                javaReptOut,
                false);

        Path cobolRept = cobolWorkDir.resolve("cbtrn03c/TRANREPT.seq");
        List<String> expectedLines = FixedWidthRecordIo.readRecords(cobolRept, TransactionReportRecordCodec.LINE_LENGTH);
        List<String> actualLines = FixedWidthRecordIo.readRecords(javaReptOut, TransactionReportRecordCodec.LINE_LENGTH);
        assertEquals(expectedLines.size(), actualLines.size(), "TRANREPT line count mismatch");
        for (int i = 0; i < expectedLines.size(); i++) {
            assertEquals(expectedLines.get(i), actualLines.get(i), "TRANREPT mismatch at line " + (i + 1));
        }
        assertArrayEquals(Files.readAllBytes(cobolRept), Files.readAllBytes(javaReptOut), "TRANREPT byte-for-byte mismatch");
        assertEquals(262, reptResult.transactionCount());
        assertEquals(451, reptResult.lineCount());
    }

    private static boolean isExecutableOnPath(String binary) {
        try {
            Process p = new ProcessBuilder("which", binary).start();
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static Path findRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("tools/golden"))) {
            dir = dir.getParent();
        }
        assertNotNull(dir, "Could not locate repository root containing tools/golden");
        return dir;
    }
}
