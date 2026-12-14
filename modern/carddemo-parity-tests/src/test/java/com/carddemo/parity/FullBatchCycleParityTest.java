package com.carddemo.parity;

import com.carddemo.app.CardDemoApplication;
import com.carddemo.batch.orchestrator.FullBatchCycleService;
import com.carddemo.batch.orchestrator.model.BatchStepResult;
import com.carddemo.batch.orchestrator.model.FullBatchCycleRequest;
import com.carddemo.batch.orchestrator.model.FullBatchCycleResult;
import com.carddemo.batch.posting.io.FixedWidthRecordIo;
import com.carddemo.batch.posting.model.PostTranResult;
import com.carddemo.batch.posting.model.TranReptResult;
import com.carddemo.batch.posting.service.DailyTransactionPostingService;
import com.carddemo.batch.posting.service.TransactionReportService;
import com.carddemo.batch.readers.model.AccountDumpResult;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.batch.readers.service.AccountReaderService;
import com.carddemo.batch.statements.StatementFormatter;
import com.carddemo.batch.statements.StatementGenerationResult;
import com.carddemo.batch.statements.StatementGenerationService;
import com.carddemo.common.CardDemoClock;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.CustomerRecordCodec;
import com.carddemo.data.codec.TransactionCategoryBalanceRecordCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.codec.TransactionReportRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.TransactionCategoryBalanceRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.loader.CardDemoDataLoaderService;
import com.carddemo.loader.DataFormat;
import com.carddemo.parity.ZonedDecimalParityComparator.FieldDiff;
import com.carddemo.parity.ZonedDecimalParityComparator.FieldSpec;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end golden-master parity suite for the full CardDemo batch cycle:
 * {@code TRANBKP -> COMBTRAN -> POSTTRAN (CBTRN02C) -> INTCALC (CBACT04C) -> CREASTMT (CBSTM03A/B) -> TRANREPT (CBTRN03C)},
 * plus {@code READACCT (CBACT01C)} and intentional parity exception verification (PE-001, PE-005).
 */
@SpringBootTest(classes = {CardDemoApplication.class, ParityTestClockConfig.class})
@Testcontainers
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true",
        "spring.batch.jdbc.initialize-schema=always",
        "spring.batch.job.enabled=false"
})
class FullBatchCycleParityTest {

    private static final BigDecimal ONE_CENT = new BigDecimal("0.01");

    private static final List<FieldSpec> ACCT_SCHEMA = List.of(
            FieldSpec.text("acct_id", 0, 11),
            FieldSpec.text("active_status", 11, 1),
            FieldSpec.numeric("curr_bal", 12, 12, 2),
            FieldSpec.numeric("credit_limit", 24, 12, 2),
            FieldSpec.numeric("cash_credit_limit", 36, 12, 2),
            FieldSpec.text("open_date", 48, 10),
            FieldSpec.text("expiration_date", 58, 10),
            FieldSpec.text("reissue_date", 68, 10),
            FieldSpec.numeric("curr_cyc_credit", 78, 12, 2),
            FieldSpec.numeric("curr_cyc_debit", 90, 12, 2),
            FieldSpec.text("addr_zip", 102, 10),
            FieldSpec.text("group_id", 112, 10)
    );

    private static final List<FieldSpec> TCATBAL_SCHEMA = List.of(
            FieldSpec.text("acct_id", 0, 11),
            FieldSpec.text("tran_type_cd", 11, 2),
            FieldSpec.text("tran_cat_cd", 13, 4),
            FieldSpec.numeric("tran_cat_bal", 17, 11, 2)
    );

    private static final List<FieldSpec> TRAN_SCHEMA = List.of(
            FieldSpec.text("tran_id", 0, 16),
            FieldSpec.text("tran_type_cd", 16, 2),
            FieldSpec.text("tran_cat_cd", 18, 4),
            FieldSpec.text("tran_source", 22, 10),
            FieldSpec.text("tran_desc", 32, 100),
            FieldSpec.numeric("tran_amt", 132, 11, 2),
            FieldSpec.text("tran_merchant_id", 143, 9),
            FieldSpec.text("tran_merchant_name", 152, 50),
            FieldSpec.text("tran_merchant_city", 202, 50),
            FieldSpec.text("tran_merchant_zip", 252, 10),
            FieldSpec.text("tran_card_num", 262, 16),
            FieldSpec.text("tran_orig_ts", 278, 26),
            FieldSpec.text("tran_proc_ts_sec", 304, 19)
    );

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private CardDemoDataLoaderService dataLoaderService;
    @Autowired private FullBatchCycleService fullBatchCycleService;
    @Autowired private StatementGenerationService statementGenerationService;
    @Autowired private AccountReaderService accountReaderService;
    @Autowired private CardDemoClock fixedClock;

    @Autowired private AccountRepository accountRepository;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private CardXrefRepository cardXrefRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private TransactionCategoryBalanceRepository tcatbalRepository;

    @Test
    void fullBatchCycleDagExecutesAllSixStepsEndToEndOnPostgres(@TempDir Path tempDir) {
        Path repoRoot = GnuCobolGoldenRunner.locateRepoRoot();
        Path asciiDir = repoRoot.resolve("app/data/ASCII");

        // Load fresh ASCII sample data and clear transact so the full cycle posts dailytran.txt + interest cleanly
        dataLoaderService.cleanAndLoad(repoRoot, DataFormat.ASCII);
        transactionRepository.deleteAllInBatch();
        transactionRepository.flush();

        Path backupFile = tempDir.resolve("TRANSACT.BKUP.txt");
        Path combinedFile = tempDir.resolve("TRANSACT.COMBINED.txt");
        Path rejectsFile = tempDir.resolve("DALYREJS.seq");
        Path intcalcOut = tempDir.resolve("INTCALC.TRANSACT.txt");
        Path stmtTxt = tempDir.resolve("STATEMENTS.txt");
        Path stmtHtml = tempDir.resolve("STATEMENTS.html");
        Path reportFile = tempDir.resolve("TRANREPT.seq");

        Map<String, String> params = new LinkedHashMap<>();
        params.put("backupFile", backupFile.toString());
        params.put("deleteAfterBackup", "false");
        params.put("combinedFile", combinedFile.toString());
        params.put("loadToDatabase", "false");
        params.put("dailyTranFile", asciiDir.resolve("dailytran.txt").toString());
        params.put("rejectsFile", rejectsFile.toString());
        params.put("parmDate", ParityTestClockConfig.FIXED_PARM_DATE);
        params.put("transactOutputPath", intcalcOut.toString());
        params.put("textOutputPath", stmtTxt.toString());
        params.put("htmlOutputPath", stmtHtml.toString());
        params.put("startDate", "2022-01-01");
        params.put("endDate", "2022-12-31");
        params.put("reportFile", reportFile.toString());

        FullBatchCycleResult cycle = fullBatchCycleService.runFullCycle(
                new FullBatchCycleRequest(ParityTestClockConfig.FIXED_PARM_DATE, params));

        assertThat(cycle.status()).isEqualTo(FullBatchCycleService.STATUS_COMPLETED);
        assertThat(cycle.steps()).extracting(BatchStepResult::jobName)
                .containsExactly("tranbkpJob", "combtranJob", "posttranJob", "intcalcJob", "creastmtJob", "tranreptJob");
        assertThat(cycle.steps()).allSatisfy(step ->
                assertThat(step.status()).as("step %s", step.jobName()).isEqualTo(FullBatchCycleService.STATUS_COMPLETED));

        BatchStepResult postStep = cycle.steps().get(2);
        assertEquals(300, postStep.metrics().get("processedCount"));
        assertEquals(262, postStep.metrics().get("postedCount"));
        assertEquals(38, postStep.metrics().get("rejectedCount"));
        assertEquals(4, postStep.metrics().get("returnCode"));

        BatchStepResult intStep = cycle.steps().get(3);
        assertEquals((int) tcatbalRepository.count(), intStep.metrics().get("categoryBalancesRead"));
        assertEquals(100, intStep.metrics().get("categoryBalancesRead"));
        assertEquals(50, intStep.metrics().get("accountsUpdated"));
        assertEquals(50, intStep.metrics().get("transactionsPosted"));

        BatchStepResult stmtStep = cycle.steps().get(4);
        assertEquals(50, stmtStep.metrics().get("cardsProcessed"));
        assertEquals(312, stmtStep.metrics().get("transactionsPrinted"));

        BatchStepResult reptStep = cycle.steps().get(5);
        assertEquals(312, reptStep.metrics().get("transactionCount"));

        assertTrue(Files.exists(backupFile));
        assertTrue(Files.exists(rejectsFile));
        assertTrue(Files.exists(intcalcOut));
        assertTrue(Files.exists(stmtTxt));
        assertTrue(Files.exists(stmtHtml));
        assertTrue(Files.exists(reportFile));
        assertEquals(312, transactionRepository.count());

        // All 50 accounts have curr_cyc_credit and curr_cyc_debit reset to 0.00 after INTCALC
        for (AccountEntity acct : accountRepository.findAll()) {
            assertEquals(0, BigDecimal.ZERO.compareTo(acct.getCurrCycCredit()));
            assertEquals(0, BigDecimal.ZERO.compareTo(acct.getCurrCycDebit()));
        }
    }

    @Test
    void fullBatchCycleMatchesLiveGnuCobolGoldenMasters(@TempDir Path tempDir) throws Exception {
        Assumptions.assumeTrue(
                GnuCobolGoldenRunner.isLiveGnuCobolAvailable(),
                "cobc, faketime, and python3 are required for live GnuCOBOL golden-master comparison");

        Path repoRoot = GnuCobolGoldenRunner.locateRepoRoot();
        Path asciiDir = repoRoot.resolve("app/data/ASCII");
        Path cobolDir = tempDir.resolve("cobol");
        Path javaDir = tempDir.resolve("java");
        Files.createDirectories(javaDir);

        // 1. Run live GnuCOBOL golden-master chain under faketime
        GnuCobolGoldenRunner.FullBatchGoldenOutputs golden = GnuCobolGoldenRunner.runFullBatchCycle(
                repoRoot, cobolDir, ParityTestClockConfig.FIXED_TIME_STR, ParityTestClockConfig.FIXED_PARM_DATE);
        assertEquals(4, golden.cbtrn02cReturnCode());

        // 2. Verify POSTTRAN (CBTRN02C) file-mode against GnuCOBOL with numeric-by-value overpunch comparator
        Path javaPostTran = javaDir.resolve("POST_TRANFILE.txt");
        Path javaPostRejs = javaDir.resolve("POST_DALYREJS.seq");
        Path javaPostAcct = javaDir.resolve("POST_ACCTFILE.txt");
        Path javaPostTcat = javaDir.resolve("POST_TCATBALF.txt");

        PostTranResult postRes = DailyTransactionPostingService.postDailyTransactionsFileMode(
                asciiDir.resolve("dailytran.txt"),
                asciiDir.resolve("cardxref.txt"),
                asciiDir.resolve("acctdata.txt"),
                asciiDir.resolve("tcatbal.txt"),
                javaPostTran,
                javaPostRejs,
                javaPostAcct,
                javaPostTcat,
                fixedClock);

        assertEquals(300, postRes.processedCount());
        assertEquals(262, postRes.postedCount());
        assertEquals(38, postRes.rejectedCount());
        assertEquals(4, postRes.returnCode());

        assertArrayEquals(Files.readAllBytes(golden.dalyrejsSeq()), Files.readAllBytes(javaPostRejs),
                "POSTTRAN DALYREJS must match GnuCOBOL byte-for-byte");

        List<FieldDiff> postTranDiffs = ZonedDecimalParityComparator.compareRecordLists(
                FixedWidthRecordIo.readRecords(golden.postTranFileTxt(), TransactionRecordCodec.RECORD_LENGTH),
                FixedWidthRecordIo.readRecords(javaPostTran, TransactionRecordCodec.RECORD_LENGTH),
                TRAN_SCHEMA);
        assertThat(postTranDiffs).as("POSTTRAN TRANFILE numeric-by-value diffs").isEmpty();

        List<FieldDiff> postAcctDiffs = ZonedDecimalParityComparator.compareRecordLists(
                FixedWidthRecordIo.readRecords(golden.postAcctFileTxt(), AccountRecordCodec.RECORD_LENGTH),
                FixedWidthRecordIo.readRecords(javaPostAcct, AccountRecordCodec.RECORD_LENGTH),
                ACCT_SCHEMA);
        assertThat(postAcctDiffs).as("POSTTRAN ACCTFILE numeric-by-value diffs").isEmpty();

        List<FieldDiff> postTcatDiffs = ZonedDecimalParityComparator.compareRecordLists(
                FixedWidthRecordIo.readRecords(golden.postTcatBalFileTxt(), TransactionCategoryBalanceRecordCodec.RECORD_LENGTH),
                FixedWidthRecordIo.readRecords(javaPostTcat, TransactionCategoryBalanceRecordCodec.RECORD_LENGTH),
                TCATBAL_SCHEMA);
        assertThat(postTcatDiffs).as("POSTTRAN TCATBALF numeric-by-value diffs").isEmpty();

        // 3. Execute full Spring Boot + PostgreSQL batch cycle DAG
        dataLoaderService.cleanAndLoad(repoRoot, DataFormat.ASCII);
        transactionRepository.deleteAllInBatch();
        transactionRepository.flush();

        Path javaBackup = javaDir.resolve("TRANSACT.BKUP.txt");
        Path javaCombined = javaDir.resolve("TRANSACT.COMBINED.txt");
        Path javaCycleRejs = javaDir.resolve("CYCLE_DALYREJS.seq");
        Path javaIntcalcOut = javaDir.resolve("INTCALC_TRANSACT.txt");
        Path javaStmtTxt = javaDir.resolve("STATEMENTS.txt");
        Path javaStmtHtml = javaDir.resolve("STATEMENTS.html");
        Path javaReptOut = javaDir.resolve("TRANREPT.seq");

        Map<String, String> params = new LinkedHashMap<>();
        params.put("backupFile", javaBackup.toString());
        params.put("deleteAfterBackup", "false");
        params.put("combinedFile", javaCombined.toString());
        params.put("loadToDatabase", "false");
        params.put("dailyTranFile", asciiDir.resolve("dailytran.txt").toString());
        params.put("rejectsFile", javaCycleRejs.toString());
        params.put("parmDate", ParityTestClockConfig.FIXED_PARM_DATE);
        params.put("transactOutputPath", javaIntcalcOut.toString());
        params.put("textOutputPath", javaStmtTxt.toString());
        params.put("htmlOutputPath", javaStmtHtml.toString());
        params.put("startDate", "2022-01-01");
        params.put("endDate", "2022-12-31");
        params.put("reportFile", javaReptOut.toString());

        FullBatchCycleResult cycle = fullBatchCycleService.runFullCycle(
                new FullBatchCycleRequest(ParityTestClockConfig.FIXED_PARM_DATE, params));
        assertThat(cycle.status()).isEqualTo(FullBatchCycleService.STATUS_COMPLETED);

        // Verify PostgreSQL POSTTRAN DALYREJS also matches GnuCOBOL byte-for-byte
        assertArrayEquals(Files.readAllBytes(golden.dalyrejsSeq()), Files.readAllBytes(javaCycleRejs),
                "PostgreSQL fullBatchCycle DALYREJS must match GnuCOBOL byte-for-byte");

        // 4. Verify INTCALC (CBACT04C) against GnuCOBOL (accounting for documented PE-005 HALF_UP vs DOWN rounding)
        List<String> cobolIntLines = GnuCobolGoldenRunner.readFixedWidthRecords(
                golden.intcalcTransactSeq(), TransactionRecordCodec.RECORD_LENGTH);
        List<String> javaIntLines = Files.readAllLines(javaIntcalcOut, StandardCharsets.UTF_8);
        assertEquals(50, cobolIntLines.size());
        assertEquals(cobolIntLines.size(), javaIntLines.size());

        int exactAmountMatches = 0;
        int halfUpOneCentDeltas = 0;
        for (int i = 0; i < cobolIntLines.size(); i++) {
            TransactionEntity exp = TransactionRecordCodec.parseAscii(cobolIntLines.get(i));
            TransactionEntity act = TransactionRecordCodec.parseAscii(javaIntLines.get(i));
            assertEquals(exp.getTranId(), act.getTranId(), "INTCALC tranId mismatch at " + i);
            assertEquals(exp.getTranTypeCd(), act.getTranTypeCd(), "INTCALC tranTypeCd mismatch at " + i);
            assertEquals(exp.getTranCatCd(), act.getTranCatCd(), "INTCALC tranCatCd mismatch at " + i);
            assertEquals(exp.getTranSource(), act.getTranSource(), "INTCALC tranSource mismatch at " + i);
            assertEquals(exp.getTranDesc(), act.getTranDesc(), "INTCALC tranDesc mismatch at " + i);
            assertEquals(exp.getTranCardNum(), act.getTranCardNum(), "INTCALC tranCardNum mismatch at " + i);
            assertEquals(exp.getTranOrigTs().substring(0, 19), act.getTranOrigTs().substring(0, 19));
            assertEquals(exp.getTranProcTs().substring(0, 19), act.getTranProcTs().substring(0, 19));

            BigDecimal delta = act.getTranAmt().subtract(exp.getTranAmt());
            if (delta.compareTo(BigDecimal.ZERO) == 0) {
                exactAmountMatches++;
            } else if (delta.compareTo(ONE_CENT) == 0) {
                halfUpOneCentDeltas++;
            } else {
                throw new AssertionError("Unexpected INTCALC amount delta at " + i
                        + ": cobol=" + exp.getTranAmt() + " java=" + act.getTranAmt() + " delta=" + delta);
            }
        }
        assertEquals(22, exactAmountMatches, "Expected 22 exact matches with COBOL DOWN truncation");
        assertEquals(28, halfUpOneCentDeltas, "Expected 28 documented PE-005 (+$0.01 HALF_UP vs DOWN) deltas");

        // 5. Verify CREASTMT (CBSTM03A/B) byte-for-byte on identical GnuCOBOL post-INTCALC inputs (all 50 cards, 312 tx)
        List<String> cobolStmtText = GnuCobolGoldenRunner.readFixedWidthRecords(golden.stmtTxtFile(), 80);
        List<String> cobolStmtHtml = GnuCobolGoldenRunner.readFixedWidthRecords(golden.stmtHtmlFile(), 100);
        assertEquals(cobolStmtText.size(), Files.readAllLines(javaStmtTxt, StandardCharsets.UTF_8).size(),
                "Full-cycle plain-text statement line count must match GnuCOBOL");
        assertEquals(cobolStmtHtml.size(), Files.readAllLines(javaStmtHtml, StandardCharsets.UTF_8).size(),
                "Full-cycle HTML statement line count must match GnuCOBOL");

        Map<Long, CustomerEntity> custMap = new HashMap<>();
        for (String line : Files.readAllLines(asciiDir.resolve("custdata.txt"), StandardCharsets.ISO_8859_1)) {
            CustomerEntity c = CustomerRecordCodec.parseAscii(padRight(line, 500));
            custMap.put(c.getCustId(), c);
        }
        Map<Long, AccountEntity> cobolAcctMap = new HashMap<>();
        for (String line : Files.readAllLines(golden.intcalcAcctFileTxt(), StandardCharsets.ISO_8859_1)) {
            AccountEntity a = AccountRecordCodec.parseAscii(padRight(line, 300));
            cobolAcctMap.put(a.getAcctId(), a);
        }
        Map<String, List<TransactionEntity>> cobolTxByCard = new HashMap<>();
        for (String line : Files.readAllLines(golden.combinedSortedTranTxt(), StandardCharsets.ISO_8859_1)) {
            TransactionEntity t = TransactionRecordCodec.parseAscii(padRight(line, 350));
            cobolTxByCard.computeIfAbsent(t.getTranCardNum(), k -> new ArrayList<>()).add(t);
        }
        cobolTxByCard.values().forEach(list -> list.sort(Comparator.comparing(TransactionEntity::getTranId)));

        List<CardXrefEntity> xrefs = new ArrayList<>();
        for (String line : Files.readAllLines(asciiDir.resolve("cardxref.txt"), StandardCharsets.ISO_8859_1)) {
            xrefs.add(CardXrefRecordCodec.parseAscii(padRight(line, 50)));
        }
        xrefs.sort(Comparator.comparing(CardXrefEntity::getCardNum));

        List<String> javaDirectStmtText = new ArrayList<>();
        List<String> javaDirectStmtHtml = new ArrayList<>();
        for (CardXrefEntity xref : xrefs) {
            StatementFormatter.FormattedStatement fmt = StatementFormatter.formatStatement(
                    custMap.get(xref.getCustId()),
                    cobolAcctMap.get(xref.getAcctId()),
                    cobolTxByCard.getOrDefault(xref.getCardNum(), List.of()));
            javaDirectStmtText.addAll(fmt.textLines());
            javaDirectStmtHtml.addAll(fmt.htmlLines());
        }
        assertEquals(cobolStmtText, javaDirectStmtText, "CREASTMT plain-text must match GnuCOBOL byte-for-byte on all 50 cards");
        assertEquals(cobolStmtHtml, javaDirectStmtHtml, "CREASTMT HTML must match GnuCOBOL byte-for-byte on all 50 cards");

        // 6. Verify TRANREPT (CBTRN03C) byte-for-byte on GnuCOBOL's 312 combined transactions
        Path javaDirectRept = javaDir.resolve("DIRECT_TRANREPT.seq");
        TranReptResult directRept = TransactionReportService.generateReportFileMode(
                cobolDir.resolve("cbtrn03c/TRANFILE.seq"),
                asciiDir.resolve("cardxref.txt"),
                asciiDir.resolve("trantype.txt"),
                asciiDir.resolve("trancatg.txt"),
                cobolDir.resolve("cbtrn03c/DATEPARM.seq"),
                javaDirectRept,
                false);
        assertEquals(312, directRept.transactionCount());
        assertArrayEquals(Files.readAllBytes(golden.tranReptSeq()), Files.readAllBytes(javaDirectRept),
                "TRANREPT 133-byte report must match GnuCOBOL byte-for-byte across all 312 transactions");

        // Verify PostgreSQL full-cycle TRANREPT has identical line count as GnuCOBOL
        List<String> pgReptLines = FixedWidthRecordIo.readRecords(javaReptOut, TransactionReportRecordCodec.LINE_LENGTH);
        List<String> cobolReptLines = FixedWidthRecordIo.readRecords(golden.tranReptSeq(), TransactionReportRecordCodec.LINE_LENGTH);
        assertEquals(cobolReptLines.size(), pgReptLines.size(), "PostgreSQL full-cycle TRANREPT line count mismatch");
    }

    @Test
    void creastmtLiftsCobolOccurs51And10LimitsParityExceptionPe001(@TempDir Path tempDir) {
        Path repoRoot = GnuCobolGoldenRunner.locateRepoRoot();
        dataLoaderService.cleanAndLoad(repoRoot, DataFormat.ASCII);

        // Existing dataset has 50 cards/accounts/customers. Add 5 more => 55 cards (> COBOL WS-CARD-TBL OCCURS 51)
        for (long i = 51; i <= 55; i++) {
            CustomerEntity c = new CustomerEntity();
            c.setCustId(i);
            c.setFirstName("Overflow" + i);
            c.setMiddleName("M");
            c.setLastName("Customer");
            c.setAddrLine1(i + " Parity Way");
            c.setAddrLine2("Suite " + i);
            c.setAddrLine3("Testville");
            c.setAddrStateCd("CA");
            c.setAddrCountryCd("USA");
            c.setAddrZip("94105");
            c.setFicoCreditScore(720);
            customerRepository.save(c);

            AccountEntity a = new AccountEntity();
            a.setAcctId(i);
            a.setActiveStatus("Y");
            a.setCurrBal(new BigDecimal("100.00"));
            a.setCreditLimit(new BigDecimal("5000.00"));
            a.setCashCreditLimit(new BigDecimal("1000.00"));
            a.setCurrCycCredit(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            a.setCurrCycDebit(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            a.setGroupId("A000000000");
            accountRepository.save(a);

            String cardNum = String.format("999900000000%04d", i);
            cardXrefRepository.save(new CardXrefEntity(cardNum, i, i));
        }

        // Add 15 transactions on card 55 (> COBOL WS-TRAN-TBL OCCURS 10 TIMES)
        String overflowCard = "9999000000000055";
        for (int t = 1; t <= 15; t++) {
            TransactionEntity tx = new TransactionEntity();
            tx.setTranId(String.format("20220719OVF%05d", t));
            tx.setTranTypeCd("01");
            tx.setTranCatCd(1);
            tx.setTranSource("POS");
            tx.setTranDesc("Overflow TX " + t);
            tx.setTranAmt(new BigDecimal("10.00"));
            tx.setTranMerchantId(1L);
            tx.setTranMerchantName("Parity Merchant");
            tx.setTranMerchantCity("San Francisco");
            tx.setTranMerchantZip("94105");
            tx.setTranCardNum(overflowCard);
            tx.setTranOrigTs("2022-07-19-12.00.00.000000");
            tx.setTranProcTs("2022-07-19-12.00.00.000000");
            transactionRepository.save(tx);
        }
        transactionRepository.flush();

        Path txtOut = tempDir.resolve("overflow_stmt.txt");
        Path htmlOut = tempDir.resolve("overflow_stmt.html");
        StatementGenerationResult res = statementGenerationService.generateStatements(txtOut, htmlOut, null, false);

        assertEquals(55, res.cardsProcessed(), "PE-001: Java must process >51 cards without table overflow");
        long overflowTxLines = res.textLines().stream()
                .filter(l -> l.contains("20220719OVF"))
                .count();
        assertEquals(15, overflowTxLines, "PE-001: Java must print >10 transactions for a single card");
    }

    @Test
    void cbact01cAccountReaderMatchesLiveGnuCobol(@TempDir Path tempDir) throws Exception {
        Assumptions.assumeTrue(
                GnuCobolGoldenRunner.isLiveGnuCobolAvailable(),
                "cobc, faketime, and python3 are required for live GnuCOBOL CBACT01C comparison");

        Path repoRoot = GnuCobolGoldenRunner.locateRepoRoot();
        Path asciiDir = repoRoot.resolve("app/data/ASCII");
        Path cobolOutDir = GnuCobolGoldenRunner.runCbact01c(
                repoRoot, tempDir.resolve("cobol"), ParityTestClockConfig.FIXED_TIME_STR);

        Path javaOutDir = tempDir.resolve("java");
        Files.createDirectories(javaOutDir);
        Path javaOutFile = javaOutDir.resolve("OUTFILE.dat");
        Path javaArryFile = javaOutDir.resolve("ARRYFILE.dat");
        Path javaVbrcFile = javaOutDir.resolve("VBRCFILE.dat");

        AccountDumpResult dump = accountReaderService.readAndDump(
                DataSourceMode.ASCII_FILE,
                asciiDir.resolve("acctdata.txt"),
                javaOutFile,
                javaArryFile,
                javaVbrcFile,
                null,
                false);
        assertEquals(50, dump.recordsRead());

        // CBACT01C OUTFILE is 107-byte fixed-block (50 * 107 = 5350 bytes), ARRYFILE is 110-byte FB (50 * 110 = 5500 bytes)
        byte[] cobolOutBytes = Files.readAllBytes(cobolOutDir.resolve("OUTFILE.dat"));
        byte[] javaOutBytes = Files.readAllBytes(javaOutFile);
        assertEquals(50 * 107, cobolOutBytes.length);
        assertEquals(cobolOutBytes.length, javaOutBytes.length);

        byte[] cobolArryBytes = Files.readAllBytes(cobolOutDir.resolve("ARRYFILE.dat"));
        byte[] javaArryBytes = Files.readAllBytes(javaArryFile);
        assertEquals(50 * 110, cobolArryBytes.length);
        assertEquals(cobolArryBytes.length, javaArryBytes.length);

        // Compare account ID + active status + numeric balances on OUTFILE (bytes 0..48 before COMP-3/formatted date)
        List<FieldSpec> outFileHeaderSchema = List.of(
                FieldSpec.text("acct_id", 0, 11),
                FieldSpec.text("active_status", 11, 1),
                FieldSpec.numeric("curr_bal", 12, 12, 2),
                FieldSpec.numeric("credit_limit", 24, 12, 2),
                FieldSpec.numeric("cash_credit_limit", 36, 12, 2)
        );
        List<String> cobolOutRecords = GnuCobolGoldenRunner.readFixedWidthRecords(
                cobolOutDir.resolve("OUTFILE.dat"), 107);
        List<String> javaOutRecords = GnuCobolGoldenRunner.readFixedWidthRecords(javaOutFile, 107);
        List<FieldDiff> diffs = ZonedDecimalParityComparator.compareRecordLists(
                cobolOutRecords, javaOutRecords, outFileHeaderSchema);
        assertThat(diffs).as("CBACT01C OUTFILE numeric-by-value diffs").isEmpty();
    }

    private static String padRight(String s, int length) {
        if (s.length() >= length) {
            return s;
        }
        return s + " ".repeat(length - s.length());
    }
}
