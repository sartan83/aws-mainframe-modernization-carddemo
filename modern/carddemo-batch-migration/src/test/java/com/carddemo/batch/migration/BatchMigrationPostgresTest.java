package com.carddemo.batch.migration;

import com.carddemo.batch.migration.config.BatchMigrationJobConfiguration;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.BinaryCompCodec;
import com.carddemo.data.codec.CardRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.CustomerRecordCodec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.ExportRecordCodec;
import com.carddemo.data.codec.ExportRecordCodec.ExportRecord;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.JobParametersInvalidException;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@SpringBootTest(classes = BatchMigrationTestApplication.class)
class BatchMigrationPostgresTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static final String FIXED_EXPORT_TS = "2026-12-14 10:15:30.00";
    private static final HexFormat HEX = HexFormat.of();

    @Autowired CbexportService exportService;
    @Autowired CbimportService importService;
    @Autowired CustomerRepository customerRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired CardXrefRepository cardXrefRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired CardRepository cardRepository;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired JobLauncher jobLauncher;
    @Autowired @Qualifier("cbexportJob") Job cbexportJob;
    @Autowired @Qualifier("cbimportJob") Job cbimportJob;

    @TempDir Path tmp;

    @BeforeEach
    void wipe() {
        transactionTemplate.executeWithoutResult(s -> {
            transactionRepository.deleteAllInBatch();
            cardRepository.deleteAllInBatch();
            cardXrefRepository.deleteAllInBatch();
            accountRepository.deleteAllInBatch();
            customerRepository.deleteAllInBatch();
        });
    }

    @Test
    void importOfLegacyExportLoadsAllFiveRecordTypes() throws IOException {
        Path outDir = tmp.resolve("out");
        ImportResult result = importService.importFile(MigrationTestData.sampleExportFile(), tmp.resolve("err"), outDir);

        assertEquals(500, result.totalRecordsRead());
        assertEquals(50, result.customersImported());
        assertEquals(50, result.accountsImported());
        assertEquals(50, result.xrefsImported());
        assertEquals(300, result.transactionsImported());
        assertEquals(50, result.cardsImported());
        assertEquals(0, result.errorsWritten());
        assertEquals(0, result.unknownRecordTypes());
        assertEquals(4, result.lowValueFieldsNormalized(), "ACCT-ADDR-ZIP and ACCT-GROUP-ID on 2 accounts");
        assertEquals(0, Files.size(tmp.resolve("err")));

        assertEquals(50, customerRepository.count());
        assertEquals(50, accountRepository.count());
        assertEquals(50, cardXrefRepository.count());
        assertEquals(300, transactionRepository.count());
        assertEquals(50, cardRepository.count());
        assertEquals(snapshotOf(MigrationTestData.sampleExportFile()), snapshotOfDatabase());

        assertEquals(50L * CustomerRecordCodec.RECORD_LENGTH, Files.size(outDir.resolve(CbimportService.CUSTOMER_OUTPUT)));
        assertEquals(50L * AccountRecordCodec.RECORD_LENGTH, Files.size(outDir.resolve(CbimportService.ACCOUNT_OUTPUT)));
        assertEquals(50L * CardXrefRecordCodec.RECORD_LENGTH, Files.size(outDir.resolve(CbimportService.XREF_OUTPUT)));
        assertEquals(300L * TransactionRecordCodec.RECORD_LENGTH, Files.size(outDir.resolve(CbimportService.TRANSACTION_OUTPUT)));
        assertEquals(50L * CardRecordCodec.RECORD_LENGTH, Files.size(outDir.resolve(CbimportService.CARD_OUTPUT)));
    }

    @Test
    void exportWritesFixedLayoutWithDeterministicHeaderAndLegacyPayloads() throws IOException {
        importService.importFile(MigrationTestData.sampleExportFile(), tmp.resolve("err"));
        Path exportFile = tmp.resolve("export.ps");
        ExportResult result = exportService.export(exportFile);

        assertEquals(FIXED_EXPORT_TS, result.exportTimestamp());
        assertEquals(500, result.totalExported());
        assertEquals(List.of(50L, 50L, 50L, 300L, 50L), List.of(result.customersExported(), result.accountsExported(),
                result.xrefsExported(), result.transactionsExported(), result.cardsExported()));
        assertEquals(500L * 500, Files.size(exportFile));

        List<byte[]> exported = MigrationTestData.exportRecords(exportFile);
        List<byte[]> legacy = MigrationTestData.exportRecords(MigrationTestData.sampleExportFile());
        byte[] expectedTs = EbcdicCodec.encodeFixed(FIXED_EXPORT_TS, 26);
        int normalizedRecords = 0;
        for (int i = 0; i < exported.size(); i++) {
            byte[] rec = exported.get(i);
            byte[] old = legacy.get(i);
            assertEquals(old[0], rec[0], "EXPORT-REC-TYPE at record " + (i + 1));
            assertArrayEquals(expectedTs, Arrays.copyOfRange(rec, 1, 27), "EXPORT-TIMESTAMP");
            assertArrayEquals(BinaryCompCodec.encode(i + 1, 4), Arrays.copyOfRange(rec, 27, 31), "EXPORT-SEQUENCE-NUM");
            assertArrayEquals(Arrays.copyOfRange(old, 31, 40), Arrays.copyOfRange(rec, 31, 40), "branch/region");
            ExportRecord legacyRecord = ExportRecordCodec.parseEbcdic(old);
            if (LowValuesNormalizer.normalize(CbimportService.entityOf(legacyRecord)) > 0) {
                normalizedRecords++;
                old = ExportRecordCodec.formatEbcdic(legacyRecord);
            }
            assertArrayEquals(Arrays.copyOfRange(old, 40, 500), Arrays.copyOfRange(rec, 40, 500),
                    "EXPORT-RECORD-DATA at record " + (i + 1));
        }
        assertEquals(2, normalizedRecords, "only the 2 accounts with LOW-VALUES alphanumerics differ from legacy");
    }

    @Test
    void exportWipeImportCompareRoundTrip() throws IOException {
        importService.importFile(MigrationTestData.sampleExportFile(), tmp.resolve("seed.err"));
        Map<String, String> before = snapshotOfDatabase();
        Path first = tmp.resolve("first.ps");
        exportService.export(first);

        wipe();
        assertEquals(0, customerRepository.count() + accountRepository.count() + cardXrefRepository.count()
                + transactionRepository.count() + cardRepository.count());

        ImportResult result = importService.importFile(first, tmp.resolve("round.err"));
        assertEquals(500, result.totalImported());
        assertEquals(0, result.errorsWritten());
        assertEquals(before, snapshotOfDatabase());

        Path second = tmp.resolve("second.ps");
        exportService.export(second);
        assertArrayEquals(Files.readAllBytes(first), Files.readAllBytes(second));
    }

    @Test
    void reimportIsIdempotentAndUpsertsChangedRows() throws IOException {
        importService.importFile(MigrationTestData.sampleExportFile(), tmp.resolve("1.err"));
        Map<String, String> once = snapshotOfDatabase();
        ImportResult again = importService.importFile(MigrationTestData.sampleExportFile(), tmp.resolve("2.err"));
        assertEquals(500, again.totalImported());
        assertEquals(0, again.errorsWritten());
        assertEquals(once, snapshotOfDatabase());
        assertEquals(500, customerRepository.count() + accountRepository.count() + cardXrefRepository.count()
                + transactionRepository.count() + cardRepository.count());

        List<byte[]> records = MigrationTestData.exportRecords(MigrationTestData.sampleExportFile());
        ExportRecord customer = ExportRecordCodec.parseEbcdic(records.get(0));
        customer.customer().setLastName("UPDATED");
        Path changed = writeRecords(tmp.resolve("changed.ps"), List.of(ExportRecordCodec.formatEbcdic(customer)));
        ImportResult update = importService.importFile(changed, tmp.resolve("3.err"));
        assertEquals(1, update.customersImported());
        assertEquals(50, customerRepository.count());
        assertEquals("UPDATED", customerRepository.findById(customer.customer().getCustId()).orElseThrow().getLastName());
    }

    @Test
    void rejectsAreReportedAndValidRecordsStillLoad() throws IOException {
        List<byte[]> legacy = MigrationTestData.exportRecords(MigrationTestData.sampleExportFile());
        byte[] customerRec = legacy.get(0);
        byte[] accountRec = legacy.get(50);
        ExportRecord xref = ExportRecordCodec.parseEbcdic(legacy.get(100));
        long custId = ExportRecordCodec.parseEbcdic(customerRec).customer().getCustId();
        long acctId = ExportRecordCodec.parseEbcdic(accountRec).account().getAcctId();

        byte[] unknown = customerRec.clone();
        unknown[0] = EbcdicCodec.encode("Z")[0];
        xref.cardXref().setCustId(custId);
        xref.cardXref().setAcctId(acctId);
        byte[] goodXref = ExportRecordCodec.formatEbcdic(xref);
        xref.cardXref().setCardNum("9999000011112222");
        xref.cardXref().setCustId(999_999_999L);
        byte[] orphanXref = ExportRecordCodec.formatEbcdic(xref);
        ExportRecord card = ExportRecordCodec.parseEbcdic(legacy.get(450));
        card.card().setAcctId(88_888_888_888L);
        byte[] orphanCard = ExportRecordCodec.formatEbcdic(card);
        byte[] blankKey = legacy.get(150).clone();
        Arrays.fill(blankKey, 40, 56, EbcdicCodec.SPACE_BYTE);
        byte[] truncated = Arrays.copyOf(customerRec, 120);

        Path file = writeRecords(tmp.resolve("mixed.ps"),
                List.of(customerRec, accountRec, unknown, goodXref, orphanXref, orphanCard, blankKey, truncated));
        Path errFile = tmp.resolve("errors.ps");
        ImportResult result = importService.importFile(file, errFile);

        assertEquals(8, result.totalRecordsRead());
        assertEquals(1, result.customersImported());
        assertEquals(1, result.accountsImported());
        assertEquals(1, result.xrefsImported());
        assertEquals(0, result.cardsImported());
        assertEquals(0, result.transactionsImported());
        assertEquals(1, result.unknownRecordTypes());
        assertEquals(List.of(
                new ImportRejection(3, "Z", 1, CbimportService.MSG_UNKNOWN_TYPE),
                new ImportRejection(5, "X", 101, CbimportService.MSG_XREF_NO_CUSTOMER),
                new ImportRejection(6, "D", sequenceOf(legacy.get(450)), CbimportService.MSG_CARD_NO_ACCOUNT),
                new ImportRejection(7, "T", sequenceOf(legacy.get(150)), CbimportService.MSG_BLANK_KEY),
                new ImportRejection(8, "C", 1, CbimportService.MSG_TRUNCATED)), result.rejections());

        List<byte[]> errors = MigrationTestData.records(Files.readAllBytes(errFile), MigrationRecordFormats.ERROR_RECORD_LENGTH);
        assertEquals(5, errors.size());
        String firstError = EbcdicCodec.decode(errors.get(0));
        assertEquals("2026121410153045+0000     |Z|0000001|" + CbimportService.MSG_UNKNOWN_TYPE,
                firstError.stripTrailing());
        assertTrue(EbcdicCodec.decode(errors.get(1)).contains("|X|0000101|" + CbimportService.MSG_XREF_NO_CUSTOMER));
        assertFalse(cardXrefRepository.existsById(xref.cardXref().getCardNum()));
        assertEquals(1, cardXrefRepository.count());
    }

    @Test
    void cbexportAndCbimportJobsRunAndRecordStatistics() throws Exception {
        importService.importFile(MigrationTestData.sampleExportFile(), tmp.resolve("seed.err"));
        Map<String, String> before = snapshotOfDatabase();
        Path exportFile = tmp.resolve("job-export.ps");
        JobExecution export = jobLauncher.run(cbexportJob, new JobParametersBuilder()
                .addString(BatchMigrationJobConfiguration.PARAM_EXPORT_FILE, exportFile.toString())
                .addLong("run", System.nanoTime())
                .toJobParameters());
        assertEquals(BatchStatus.COMPLETED, export.getStatus());
        assertEquals(500L, export.getExecutionContext().getLong("totalExported"));
        assertEquals(FIXED_EXPORT_TS, export.getExecutionContext().getString("exportTimestamp"));

        wipe();
        Path errFile = tmp.resolve("job.err");
        Path outDir = tmp.resolve("job-out");
        JobExecution imp = jobLauncher.run(cbimportJob, new JobParametersBuilder()
                .addString(BatchMigrationJobConfiguration.PARAM_IMPORT_FILE, exportFile.toString())
                .addString(BatchMigrationJobConfiguration.PARAM_ERROR_FILE, errFile.toString())
                .addString(BatchMigrationJobConfiguration.PARAM_OUTPUT_DIR, outDir.toString())
                .addLong("run", System.nanoTime())
                .toJobParameters());
        assertEquals(BatchStatus.COMPLETED, imp.getStatus());
        assertEquals(500L, imp.getExecutionContext().getLong("totalRecordsRead"));
        assertEquals(300L, imp.getExecutionContext().getLong("transactionsImported"));
        assertEquals(0L, imp.getExecutionContext().getLong("errorsWritten"));
        assertEquals(before, snapshotOfDatabase());
        assertTrue(Files.exists(outDir.resolve(CbimportService.CARD_OUTPUT)));
    }

    @Test
    void jobsRejectMissingFileParameters() {
        JobParameters empty = new JobParametersBuilder().addLong("run", System.nanoTime()).toJobParameters();
        assertThrows(JobParametersInvalidException.class, () -> jobLauncher.run(cbexportJob, empty));
        assertThrows(JobParametersInvalidException.class, () -> jobLauncher.run(cbimportJob, empty));
    }

    @Test
    void failedImportRollsBackEverything() throws IOException {
        CustomerEntity c = ExportRecordCodec.parseEbcdic(
                MigrationTestData.exportRecords(MigrationTestData.sampleExportFile()).get(0)).customer();
        AccountEntity a = ExportRecordCodec.parseEbcdic(
                MigrationTestData.exportRecords(MigrationTestData.sampleExportFile()).get(50)).account();
        Path file = writeRecords(tmp.resolve("ok.ps"), List.of(
                ExportRecordCodec.formatEbcdic(ExportRecord.ofCustomer("ts", 1, "0001", "NORTH", c)),
                ExportRecordCodec.formatEbcdic(ExportRecord.ofAccount("ts", 2, "0001", "NORTH", a))));
        Path unwritableErr = tmp.resolve("ok.ps").resolve("not-a-dir").resolve("err");
        assertThrows(IOException.class, () -> importService.importFile(file, unwritableErr));
        assertFalse(customerRepository.existsById(c.getCustId()));
        assertFalse(accountRepository.existsById(a.getAcctId()));
    }

    private static long sequenceOf(byte[] rec) {
        return BinaryCompCodec.decodeUnsigned(rec, 27, 4);
    }

    private static Path writeRecords(Path file, List<byte[]> records) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] r : records) {
            out.write(r);
        }
        return Files.write(file, out.toByteArray());
    }

    private static Map<String, String> snapshotOf(Path exportFile) {
        Map<String, String> snapshot = new TreeMap<>();
        for (byte[] rec : MigrationTestData.exportRecords(exportFile)) {
            ExportRecord r = ExportRecordCodec.parseEbcdic(rec);
            LowValuesNormalizer.normalize(CbimportService.entityOf(r));
            put(snapshot, r);
        }
        return snapshot;
    }

    private Map<String, String> snapshotOfDatabase() {
        Map<String, String> snapshot = new TreeMap<>();
        customerRepository.findAll().forEach(c -> put(snapshot, ExportRecord.ofCustomer("", 0, "", "", c)));
        accountRepository.findAll().forEach(a -> put(snapshot, ExportRecord.ofAccount("", 0, "", "", a)));
        cardXrefRepository.findAll().forEach(x -> put(snapshot, ExportRecord.ofCardXref("", 0, "", "", x)));
        transactionRepository.findAll().forEach(t -> put(snapshot, ExportRecord.ofTransaction("", 0, "", "", t)));
        cardRepository.findAll().forEach(d -> put(snapshot, ExportRecord.ofCard("", 0, "", "", d)));
        return snapshot;
    }

    private static void put(Map<String, String> snapshot, ExportRecord r) {
        String key = switch (r.recType()) {
            case "C" -> "C" + r.customer().getCustId();
            case "A" -> "A" + r.account().getAcctId();
            case "X" -> "X" + r.cardXref().getCardNum();
            case "T" -> "T" + r.transaction().getTranId();
            case "D" -> "D" + r.card().getCardNum();
            default -> throw new IllegalArgumentException(r.recType());
        };
        byte[] bytes = ExportRecordCodec.formatEbcdic(r);
        snapshot.put(key, HEX.formatHex(bytes, ExportRecordCodec.HEADER_LENGTH, bytes.length));
    }
}
