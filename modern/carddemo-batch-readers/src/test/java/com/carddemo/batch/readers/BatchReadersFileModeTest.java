package com.carddemo.batch.readers;

import com.carddemo.batch.readers.io.Cbact01cRecordFormatter;
import com.carddemo.batch.readers.io.FixedWidthFileIO;
import com.carddemo.batch.readers.model.AccountDumpResult;
import com.carddemo.batch.readers.model.CardDumpResult;
import com.carddemo.batch.readers.model.CardXrefDumpResult;
import com.carddemo.batch.readers.model.CustomerDumpResult;
import com.carddemo.batch.readers.model.DailyTranVerifyResult;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.batch.readers.model.ReproResult;
import com.carddemo.batch.readers.model.TranCatBalPrintResult;
import com.carddemo.batch.readers.service.AccountReaderService;
import com.carddemo.batch.readers.service.CardReaderService;
import com.carddemo.batch.readers.service.CardXrefReaderService;
import com.carddemo.batch.readers.service.CustomerReaderService;
import com.carddemo.batch.readers.service.DailyTransactionVerifierService;
import com.carddemo.batch.readers.service.PrintCategoryBalanceService;
import com.carddemo.batch.readers.service.ReproUtilityService;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.CardRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.CustomerRecordCodec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.TransactionCategoryBalanceRecordCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.TransactionEntity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BatchReadersFileModeTest {

    private static Path asciiDir;

    @BeforeAll
    static void locateSampleData() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("app/data/ASCII"))) {
            dir = dir.getParent();
        }
        assertNotNull(dir, "Could not locate repository root containing app/data/ASCII");
        asciiDir = dir.resolve("app/data/ASCII");
    }

    @Test
    void cbact01cReadsAsciiAndEbcdicSampleAccountsAndWritesAllOutputs(@TempDir Path tempDir) throws IOException {
        AccountReaderService service = new AccountReaderService(null);
        Path outFile = tempDir.resolve("acct.pscomp");
        Path arryFile = tempDir.resolve("acct.arryps");
        Path vbrcFile = tempDir.resolve("acct.vbps");
        Path displayFile = tempDir.resolve("acct.sysout.txt");

        AccountDumpResult res = service.readAndDump(
                DataSourceMode.ASCII_FILE,
                asciiDir.resolve("acctdata.txt"),
                outFile,
                arryFile,
                vbrcFile,
                displayFile,
                true);

        assertEquals(50, res.recordsRead());
        assertEquals(100, res.vbrcRecordsWritten());
        assertEquals(AccountReaderService.START_BANNER, res.displayLines().getFirst());
        assertEquals(AccountReaderService.END_BANNER, res.displayLines().getLast());
        assertEquals(50L * Cbact01cRecordFormatter.OUTFILE_RECORD_LENGTH, Files.size(outFile));
        assertEquals(50L * Cbact01cRecordFormatter.ARRYFILE_RECORD_LENGTH, Files.size(arryFile));
        // Each account emits (4+12) + (4+39) = 59 bytes in EBCDIC VB format
        assertEquals(50L * 59L, Files.size(vbrcFile));
        assertTrue(Files.exists(displayFile));

        // Convert acctdata.txt to EBCDIC via REPRO and re-read in EBCDIC_FILE mode
        ReproUtilityService repro = new ReproUtilityService(null, null, null, null, null, null);
        Path ebcdicAcct = tempDir.resolve("acctdata.ebcdic");
        ReproResult reproRes = repro.reproFileToFile(
                asciiDir.resolve("acctdata.txt"),
                DataSourceMode.ASCII_FILE,
                ebcdicAcct,
                DataSourceMode.EBCDIC_FILE,
                AccountRecordCodec.RECORD_LENGTH,
                false);
        assertEquals(50, reproRes.recordsCopied());

        Path vbrcAscii = tempDir.resolve("acct.vbps.ascii");
        AccountDumpResult ebcdicDump = service.readAndDump(
                DataSourceMode.EBCDIC_FILE, ebcdicAcct, null, null, vbrcAscii, null, false);
        assertEquals(50, ebcdicDump.recordsRead());
        assertEquals(100, Files.readAllLines(vbrcAscii).size());
    }

    @Test
    void cbact02cCbact03cCbcus01cReadAllSampleFilesInAsciiAndEbcdic(@TempDir Path tempDir) throws IOException {
        ReproUtilityService repro = new ReproUtilityService(null, null, null, null, null, null);

        // CBACT02C (READCARD)
        CardReaderService cardService = new CardReaderService(null);
        Path cardOut = tempDir.resolve("card.sysout.txt");
        CardDumpResult cardRes = cardService.readAndDump(
                DataSourceMode.ASCII_FILE, asciiDir.resolve("carddata.txt"), cardOut);
        assertEquals(50, cardRes.recordsRead());
        assertEquals(52, cardRes.displayLines().size());
        assertEquals(CardReaderService.START_BANNER, cardRes.displayLines().getFirst());
        assertEquals(CardRecordCodec.RECORD_LENGTH, cardRes.displayLines().get(1).length());

        Path cardEbcdic = tempDir.resolve("carddata.ebcdic");
        repro.reproFileToFile(
                asciiDir.resolve("carddata.txt"), DataSourceMode.ASCII_FILE,
                cardEbcdic, DataSourceMode.EBCDIC_FILE, CardRecordCodec.RECORD_LENGTH, false);
        assertEquals(50, cardService.readAndDump(DataSourceMode.EBCDIC_FILE, cardEbcdic, null).recordsRead());

        // CBACT03C (READXREF)
        CardXrefReaderService xrefService = new CardXrefReaderService(null);
        CardXrefDumpResult xrefRes = xrefService.readAndDump(
                DataSourceMode.ASCII_FILE, asciiDir.resolve("cardxref.txt"), tempDir.resolve("xref.sysout.txt"));
        assertEquals(50, xrefRes.recordsRead());
        assertEquals(CardXrefRecordCodec.RECORD_LENGTH, xrefRes.displayLines().get(1).length());

        Path xrefEbcdic = tempDir.resolve("cardxref.ebcdic");
        repro.reproFileToFile(
                asciiDir.resolve("cardxref.txt"), DataSourceMode.ASCII_FILE,
                xrefEbcdic, DataSourceMode.EBCDIC_FILE, CardXrefRecordCodec.RECORD_LENGTH, false);
        assertEquals(50, xrefService.readAndDump(DataSourceMode.EBCDIC_FILE, xrefEbcdic, null).recordsRead());

        // CBCUS01C (READCUST)
        CustomerReaderService custService = new CustomerReaderService(null);
        CustomerDumpResult custRes = custService.readAndDump(
                DataSourceMode.ASCII_FILE, asciiDir.resolve("custdata.txt"), tempDir.resolve("cust.sysout.txt"));
        assertEquals(50, custRes.recordsRead());
        assertEquals(CustomerRecordCodec.RECORD_LENGTH, custRes.displayLines().get(1).length());

        Path custEbcdic = tempDir.resolve("custdata.ebcdic");
        repro.reproFileToFile(
                asciiDir.resolve("custdata.txt"), DataSourceMode.ASCII_FILE,
                custEbcdic, DataSourceMode.EBCDIC_FILE, CustomerRecordCodec.RECORD_LENGTH, false);
        assertEquals(50, custService.readAndDump(DataSourceMode.EBCDIC_FILE, custEbcdic, null).recordsRead());
    }

    @Test
    void cbtrn01cVerifiesSampleDailyTranAndLogsMissingCardAccountAndLowValues(@TempDir Path tempDir) throws IOException {
        DailyTransactionVerifierService service = new DailyTransactionVerifierService(null, null, null);

        // 1. Real sample dataset in app/data/ASCII/
        DailyTranVerifyResult sampleResult = service.verify(
                DataSourceMode.ASCII_FILE,
                asciiDir.resolve("dailytran.txt"),
                asciiDir.resolve("cardxref.txt"),
                asciiDir.resolve("acctdata.txt"),
                tempDir.resolve("cbtrn01c.sysout.txt"));

        assertEquals(300, sampleResult.recordsRead());
        assertEquals(300, sampleResult.verifiedCount() + sampleResult.missingXrefCount() + sampleResult.missingAccountCount());
        assertTrue(sampleResult.verifiedCount() > 0);
        assertEquals(DailyTransactionVerifierService.START_BANNER, sampleResult.displayLines().getFirst());
        assertEquals(DailyTransactionVerifierService.END_BANNER, sampleResult.displayLines().getLast());

        // 2. Synthetic test covering: valid card+acct, missing XREF card, missing ACCT ID, and LOW-VALUES placeholder
        Path synthTran = tempDir.resolve("synth_dalytran.txt");
        Path synthXref = tempDir.resolve("synth_xref.txt");
        Path synthAcct = tempDir.resolve("synth_acct.txt");

        TransactionEntity validTran = buildTran("TRAN000000000001", "4000111122223333");
        TransactionEntity badCardTran = buildTran("TRAN000000000002", "9999888877776666");
        TransactionEntity badAcctTran = buildTran("TRAN000000000003", "4000111122224444");
        String lowValuesLine = String.valueOf(EbcdicCodec.LOW_VALUES_CHAR).repeat(TransactionRecordCodec.RECORD_LENGTH);

        FixedWidthFileIO.writeAsciiLines(synthTran, List.of(
                TransactionRecordCodec.formatAscii(validTran),
                TransactionRecordCodec.formatAscii(badCardTran),
                TransactionRecordCodec.formatAscii(badAcctTran),
                lowValuesLine));
        FixedWidthFileIO.writeAsciiLines(synthXref, List.of(
                "400011112222333300000000100000000001              ",
                "400011112222444400000000200000000999              "));
        // Only account 00000000001 exists; 00000000999 is missing
        FixedWidthFileIO.writeAsciiLines(synthAcct, List.of(
                Files.readAllLines(asciiDir.resolve("acctdata.txt")).getFirst()));

        DailyTranVerifyResult synthResult = service.verify(
                DataSourceMode.ASCII_FILE, synthTran, synthXref, synthAcct, null);

        assertEquals(3, synthResult.recordsRead());
        assertEquals(1, synthResult.verifiedCount());
        assertEquals(1, synthResult.missingXrefCount());
        assertEquals(1, synthResult.missingAccountCount());
        assertEquals(1, synthResult.skippedLowValuesCount());
        assertEquals(2, synthResult.notices().size());
        assertTrue(synthResult.notices().get(0).contains("COULD NOT BE VERIFIED. SKIPPING TRANSACTION ID-TRAN000000000002"));
        assertEquals("ACCOUNT 00000000999 NOT FOUND", synthResult.notices().get(1));
    }

    @Test
    void prtcatblAndReproUtilitiesWorkOnSampleTcatbal(@TempDir Path tempDir) throws IOException {
        PrintCategoryBalanceService service = new PrintCategoryBalanceService(null);
        Path backupFile = tempDir.resolve("tcatbalf.bkup");
        Path reportFile = tempDir.resolve("tcatbalf.rept");

        TranCatBalPrintResult result = service.printCategoryBalances(
                DataSourceMode.ASCII_FILE,
                asciiDir.resolve("tcatbal.txt"),
                backupFile,
                reportFile,
                true);

        assertEquals(50, result.recordsRead());
        assertEquals(50, result.reportLines().size());
        assertEquals(50L * TransactionCategoryBalanceRecordCodec.RECORD_LENGTH, Files.size(backupFile));
        assertTrue(result.reportLines().stream().allMatch(line -> line.length() == 40));
        assertEquals("00000000001 01 0001 000000000.00        ", result.reportLines().getFirst());

        // Verify REPRO delete helper (IEFBR14)
        ReproUtilityService repro = new ReproUtilityService(null, null, null, null, null, null);
        assertTrue(repro.deleteDatasetIfExists(reportFile));
        assertFalse(Files.exists(reportFile));
        assertFalse(repro.deleteDatasetIfExists(reportFile));
    }

    private static TransactionEntity buildTran(String id, String cardNum) {
        TransactionEntity t = new TransactionEntity();
        t.setTranId(id);
        t.setTranTypeCd("01");
        t.setTranCatCd(1);
        t.setTranSource("POS TERM");
        t.setTranDesc("Test Purchase");
        t.setTranAmt(new BigDecimal("25.00"));
        t.setTranMerchantId(123456789L);
        t.setTranMerchantName("Test Merchant");
        t.setTranMerchantCity("Austin");
        t.setTranMerchantZip("78701");
        t.setTranCardNum(cardNum);
        t.setTranOrigTs("2022-07-01-01.00.00.000000");
        t.setTranProcTs("2022-07-01-02.00.00.000000");
        return t;
    }
}
