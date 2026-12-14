package com.carddemo.batch.statements;

import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.CustomerRecordCodec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.ZonedDecimalCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.TransactionEntity;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Live GnuCOBOL parity test comparing Java {@link StatementFormatter} output byte-for-byte
 * against compiled {@code CBSTM03A.CBL} + {@code CBSTM03B.CBL} when {@code cobc} is available.
 */
class GnuCobolStatementParityTest {

    @Test
    void cbstm03aPlainTextAndHtmlMatchGnuCobolByteForByte(@TempDir Path tempDir) throws Exception {
        Assumptions.assumeTrue(isExecutableOnPath("cobc"), "cobc (GnuCOBOL) not installed; skipping live parity test");
        Assumptions.assumeTrue(isExecutableOnPath("python3"), "python3 not installed; skipping live parity test");

        Path repoRoot = locateRepoRoot();
        Path goldenScript = repoRoot.resolve("tools/golden/golden.py");
        Assumptions.assumeTrue(Files.exists(goldenScript), "tools/golden/golden.py not found");

        // Build deterministic test records
        CustomerEntity cust1 = new CustomerEntity();
        cust1.setCustId(1L);
        cust1.setFirstName("Immanuel");
        cust1.setMiddleName("Madeline");
        cust1.setLastName("Kessler");
        cust1.setAddrLine1("618 Deshaun Route");
        cust1.setAddrLine2("Apt. 802");
        cust1.setAddrLine3("Altenwerthshire");
        cust1.setAddrStateCd("NC");
        cust1.setAddrCountryCd("USA");
        cust1.setAddrZip("12546");
        cust1.setFicoCreditScore(274);

        AccountEntity acct1 = new AccountEntity();
        acct1.setAcctId(1L);
        acct1.setActiveStatus("Y");
        acct1.setCurrBal(new BigDecimal("19.40"));
        acct1.setCreditLimit(new BigDecimal("202.00"));
        acct1.setCashCreditLimit(new BigDecimal("102.00"));
        acct1.setGroupId("A000000000");

        CardXrefEntity xref1 = new CardXrefEntity("0500024453765740", 1L, 1L);

        // Second customer/account/card: negative balance, multi-word city, 0 transactions
        CustomerEntity cust2 = new CustomerEntity();
        cust2.setCustId(2L);
        cust2.setFirstName("Enrico");
        cust2.setMiddleName("April");
        cust2.setLastName("Rosenbaum");
        cust2.setAddrLine1("4917 Myrna Flats");
        cust2.setAddrLine2("Apt. 453");
        cust2.setAddrLine3("West Bernita");
        cust2.setAddrStateCd("IN");
        cust2.setAddrCountryCd("USA");
        cust2.setAddrZip("22770");
        cust2.setFicoCreditScore(268);

        AccountEntity acct2 = new AccountEntity();
        acct2.setAcctId(2L);
        acct2.setActiveStatus("Y");
        acct2.setCurrBal(new BigDecimal("-15.25"));
        acct2.setCreditLimit(new BigDecimal("613.00"));
        acct2.setCashCreditLimit(new BigDecimal("544.80"));
        acct2.setGroupId("A000000000");

        CardXrefEntity xref2 = new CardXrefEntity("0683586198171516", 2L, 2L);

        TransactionEntity tx1 = new TransactionEntity();
        tx1.setTranId("2022071800000001");
        tx1.setTranTypeCd("01");
        tx1.setTranCatCd(1);
        tx1.setTranSource("POS");
        tx1.setTranDesc("Coffee Shop Purchase");
        tx1.setTranAmt(new BigDecimal("12.50"));
        tx1.setTranCardNum("0500024453765740");
        tx1.setTranOrigTs("2022-07-18-09.00.00.000000");
        tx1.setTranProcTs("2022-07-18-09.00.00.000000");

        TransactionEntity tx2 = new TransactionEntity();
        tx2.setTranId("2022071800000002");
        tx2.setTranTypeCd("01");
        tx2.setTranCatCd(2);
        tx2.setTranSource("POS");
        tx2.setTranDesc("Credit Adjustment");
        tx2.setTranAmt(new BigDecimal("-4.25"));
        tx2.setTranCardNum("0500024453765740");
        tx2.setTranOrigTs("2022-07-18-10.00.00.000000");
        tx2.setTranProcTs("2022-07-18-10.00.00.000000");

        // Write flat ASCII inputs for GnuCOBOL indexed loader
        Path buildDir = tempDir.resolve("build");
        Path dataDir = tempDir.resolve("data");
        Files.createDirectories(dataDir);

        Path custFlat = dataDir.resolve("cust.txt");
        Path acctFlat = dataDir.resolve("acct.txt");
        Path xrefFlat = dataDir.resolve("xref.txt");
        Path trnxFlat = dataDir.resolve("trnx.txt");

        Files.write(custFlat, List.of(
                CustomerRecordCodec.formatAscii(cust1),
                CustomerRecordCodec.formatAscii(cust2)), StandardCharsets.ISO_8859_1);
        Files.write(acctFlat, List.of(
                AccountRecordCodec.formatAscii(acct1),
                AccountRecordCodec.formatAscii(acct2)), StandardCharsets.ISO_8859_1);
        Files.write(xrefFlat, List.of(
                CardXrefRecordCodec.formatAscii(xref1),
                CardXrefRecordCodec.formatAscii(xref2)), StandardCharsets.ISO_8859_1);
        Files.write(trnxFlat, List.of(formatTrnxAscii(tx1), formatTrnxAscii(tx2)), StandardCharsets.ISO_8859_1);

        // Compile CBSTM03A (+ CBSTM03B), load indexed files, and execute via golden.py
        String pyRunner = """
                import sys
                from pathlib import Path
                sys.path.insert(0, str(Path(sys.argv[1])))
                import golden

                build_dir = Path(sys.argv[2])
                data_dir = Path(sys.argv[3])
                binary, comp = golden.compile_program("CBSTM03A", build_dir)
                assert comp.returncode == 0 and binary is not None, f"compile failed: {comp.stderr}"

                cust_idx = data_dir / "CUSTFILE.idx"
                acct_idx = data_dir / "ACCTFILE.idx"
                xref_idx = data_dir / "XREFFILE.idx"
                trnx_idx = data_dir / "TRNXFILE.idx"

                golden.load_indexed_file(data_dir / "cust.txt", cust_idx, golden.KNOWN_INDEXED_LAYOUTS["CUSTFILE"], build_dir)
                golden.load_indexed_file(data_dir / "acct.txt", acct_idx, golden.KNOWN_INDEXED_LAYOUTS["ACCTFILE"], build_dir)
                golden.load_indexed_file(data_dir / "xref.txt", xref_idx, golden.KNOWN_INDEXED_LAYOUTS["XREFFILE"], build_dir)
                trnx_layout = golden.IndexedLayout(record_length=350, key_offset=0, key_length=32)
                golden.load_indexed_file(data_dir / "trnx.txt", trnx_idx, trnx_layout, build_dir)

                stmt_out = data_dir / "STMTFILE.dat"
                html_out = data_dir / "HTMLFILE.dat"
                res = golden.run_binary(
                    binary,
                    {
                        "CUSTFILE": cust_idx,
                        "ACCTFILE": acct_idx,
                        "XREFFILE": xref_idx,
                        "TRNXFILE": trnx_idx,
                        "STMTFILE": stmt_out,
                        "HTMLFILE": html_out,
                    },
                    use_faketime=False,
                    cwd=data_dir,
                )
                assert res.returncode == 0, f"CBSTM03A failed rc={res.returncode}: {res.stdout} {res.stderr}"
                """;

        Process proc = new ProcessBuilder(
                "python3", "-c", pyRunner,
                repoRoot.resolve("tools/golden").toString(),
                buildDir.toString(),
                dataDir.toString()
        ).redirectErrorStream(true).start();
        String output = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int rc = proc.waitFor();
        assertEquals(0, rc, "GnuCOBOL CBSTM03A harness failed:\n" + output);

        // Read GnuCOBOL fixed-width sequential outputs (80-byte STMTFILE, 100-byte HTMLFILE)
        List<String> cobolTextLines = readFixedWidthRecords(dataDir.resolve("STMTFILE.dat"), 80);
        List<String> cobolHtmlLines = readFixedWidthRecords(dataDir.resolve("HTMLFILE.dat"), 100);
        assertTrue(!cobolTextLines.isEmpty(), "Expected non-empty COBOL STMTFILE");
        assertTrue(!cobolHtmlLines.isEmpty(), "Expected non-empty COBOL HTMLFILE");

        // Compare against Java StatementFormatter output line-by-line for both cards
        StatementFormatter.FormattedStatement javaFormatted1 =
                StatementFormatter.formatStatement(cust1, acct1, List.of(tx1, tx2));
        StatementFormatter.FormattedStatement javaFormatted2 =
                StatementFormatter.formatStatement(cust2, acct2, List.of());

        List<String> javaTextLines = new ArrayList<>();
        javaTextLines.addAll(javaFormatted1.textLines());
        javaTextLines.addAll(javaFormatted2.textLines());

        List<String> javaHtmlLines = new ArrayList<>();
        javaHtmlLines.addAll(javaFormatted1.htmlLines());
        javaHtmlLines.addAll(javaFormatted2.htmlLines());

        assertEquals(cobolTextLines, javaTextLines, "Plain-text statement mismatch vs GnuCOBOL CBSTM03A");
        assertEquals(cobolHtmlLines, javaHtmlLines, "HTML statement mismatch vs GnuCOBOL CBSTM03A");
    }

    /**
     * Formats a {@link TransactionEntity} into the 350-byte {@code COSTM01.CPY} ({@code TRNX-RECORD})
     * layout produced by {@code CREASTMT.JCL STEP010}.
     */
    private static String formatTrnxAscii(TransactionEntity e) {
        StringBuilder sb = new StringBuilder(350);
        sb.append(EbcdicCodec.padRight(e.getTranCardNum(), 16));
        sb.append(EbcdicCodec.padRight(e.getTranId(), 16));
        sb.append(EbcdicCodec.padRight(e.getTranTypeCd(), 2));
        sb.append(EbcdicCodec.padLeftZero(e.getTranCatCd(), 4));
        sb.append(EbcdicCodec.padRight(e.getTranSource(), 10));
        sb.append(EbcdicCodec.padRight(e.getTranDesc(), 100));
        sb.append(ZonedDecimalCodec.encode(e.getTranAmt(), 11, 2));
        sb.append(EbcdicCodec.padLeftZero(e.getTranMerchantId() == null ? 0L : e.getTranMerchantId(), 9));
        sb.append(EbcdicCodec.padRight(e.getTranMerchantName(), 50));
        sb.append(EbcdicCodec.padRight(e.getTranMerchantCity(), 50));
        sb.append(EbcdicCodec.padRight(e.getTranMerchantZip(), 10));
        sb.append(EbcdicCodec.padRight(e.getTranOrigTs(), 26));
        sb.append(EbcdicCodec.padRight(e.getTranProcTs(), 26));
        sb.append(" ".repeat(20));
        return sb.toString();
    }

    private static List<String> readFixedWidthRecords(Path path, int recordWidth) throws IOException {
        byte[] all = Files.readAllBytes(path);
        List<String> records = new ArrayList<>();
        for (int offset = 0; offset + recordWidth <= all.length; offset += recordWidth) {
            records.add(new String(all, offset, recordWidth, StandardCharsets.ISO_8859_1));
        }
        return records;
    }

    private static Path locateRepoRoot() {
        Path cur = Path.of("").toAbsolutePath();
        while (cur != null) {
            if (Files.exists(cur.resolve("tools/golden/golden.py"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        return Path.of("").toAbsolutePath();
    }

    private static boolean isExecutableOnPath(String command) {
        try {
            Process p = new ProcessBuilder("which", command).start();
            return p.waitFor() == 0;
        } catch (Exception ex) {
            return false;
        }
    }
}
