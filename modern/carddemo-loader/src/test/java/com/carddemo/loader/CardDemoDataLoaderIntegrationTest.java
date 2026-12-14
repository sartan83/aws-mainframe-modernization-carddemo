package com.carddemo.loader;

import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.data.repository.UserSecurityRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@SpringBootTest(classes = CardDemoLoaderTestApplication.class)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true"
})
class CardDemoDataLoaderIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private CardDemoDataLoaderService loaderService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private UserSecurityRepository userSecurityRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private PendingAuthSummaryRepository pendingAuthSummaryRepository;

    @Autowired
    private PendingAuthDetailRepository pendingAuthDetailRepository;

    @Test
    void runnerIsDisabledByDefault() {
        assertTrue(applicationContext.getBeansOfType(CardDemoLoaderRunner.class).isEmpty());
    }

    @Test
    void loadsRealAsciiAndEbcdicDatasetsWithExactRowCountMonetaryAndChecksumParity() {
        Path repoRoot = CardDemoDataLoaderService.locateRepoRoot();

        DataLoadReport asciiReport = loaderService.cleanAndLoad(repoRoot, DataFormat.ASCII);
        assertExpectedRowCounts(asciiReport);
        assertEquals(0L, asciiReport.skippedPlaceholderRecords());

        DataLoadReport ebcdicReport = loaderService.cleanAndLoad(repoRoot, DataFormat.EBCDIC);
        assertExpectedRowCounts(ebcdicReport);
        assertEquals(1L, ebcdicReport.skippedPlaceholderRecords());

        // Exact row-count and monetary-sum parity between ASCII and EBCDIC loads
        assertEquals(asciiReport.tableRowCounts(), ebcdicReport.tableRowCounts());
        assertEquals(asciiReport.monetaryTotals(), ebcdicReport.monetaryTotals());
        assertEquals(new BigDecimal("12269.00"), ebcdicReport.sumCurrBal());
        assertEquals(new BigDecimal("104801.54"), ebcdicReport.sumTranAmt());

        // Exact SHA-256 checksum parity on the 10 byte-equivalent tables
        for (String table : CardDemoDataLoaderService.LOAD_ORDER) {
            assertEquals(64, asciiReport.tableChecksums().get(table).length());
            assertEquals(64, ebcdicReport.tableChecksums().get(table).length());
            if (!CardDemoDataLoaderService.TABLE_ACCTDAT.equals(table)
                    && !CardDemoDataLoaderService.TABLE_DISCGRP.equals(table)) {
                assertEquals(
                        asciiReport.tableChecksums().get(table),
                        ebcdicReport.tableChecksums().get(table),
                        "Checksum mismatch between ASCII and EBCDIC for table " + table);
            }
        }
        assertEquals(64, asciiReport.overallChecksum().length());
        assertEquals(64, ebcdicReport.overallChecksum().length());

        // Verify PostgreSQL SQL aggregates directly against the DataLoadReport
        BigDecimal sqlSumCurrBal = jdbcTemplate.queryForObject("SELECT SUM(curr_bal) FROM acctdat", BigDecimal.class);
        BigDecimal sqlSumCreditLimit = jdbcTemplate.queryForObject("SELECT SUM(credit_limit) FROM acctdat", BigDecimal.class);
        BigDecimal sqlSumTcatBal = jdbcTemplate.queryForObject("SELECT SUM(tran_cat_bal) FROM tcatbalf", BigDecimal.class);
        BigDecimal sqlSumTranAmt = jdbcTemplate.queryForObject("SELECT SUM(tran_amt) FROM transact", BigDecimal.class);
        BigDecimal sqlSumAuthApproved = jdbcTemplate.queryForObject(
                "SELECT SUM(approved_auth_amt) FROM pending_auth_summary", BigDecimal.class);
        BigDecimal sqlSumDetailTranAmt = jdbcTemplate.queryForObject(
                "SELECT SUM(transaction_amt) FROM pending_auth_detail", BigDecimal.class);

        assertEquals(0, ebcdicReport.sumCurrBal().compareTo(sqlSumCurrBal));
        assertEquals(0, ebcdicReport.monetaryTotals().sumAccountCreditLimit().compareTo(sqlSumCreditLimit));
        assertEquals(0, ebcdicReport.monetaryTotals().sumTcatBal().compareTo(sqlSumTcatBal));
        assertEquals(0, ebcdicReport.sumTranAmt().compareTo(sqlSumTranAmt));
        assertEquals(0, ebcdicReport.monetaryTotals().sumPendingAuthApprovedAmt().compareTo(sqlSumAuthApproved));
        assertEquals(0, ebcdicReport.monetaryTotals().sumPendingAuthDetailTranAmt().compareTo(sqlSumDetailTranAmt));

        assertTrue(ebcdicReport.sumCurrBal().compareTo(BigDecimal.ZERO) > 0);
        assertTrue(ebcdicReport.sumTranAmt().compareTo(BigDecimal.ZERO) > 0);
    }

    @Test
    void loadAllIsIdempotentAndCleanAndLoadResetsDirtyState() {
        Path repoRoot = CardDemoDataLoaderService.locateRepoRoot();

        DataLoadReport first = loaderService.cleanAndLoad(repoRoot, DataFormat.EBCDIC);
        DataLoadReport second = loaderService.loadAll(repoRoot, DataFormat.EBCDIC);

        assertEquals(first.tableRowCounts(), second.tableRowCounts());
        assertEquals(first.monetaryTotals(), second.monetaryTotals());
        assertEquals(first.overallChecksum(), second.overallChecksum());

        // Dirty the database, then verify cleanAndLoad restores exact deterministic state
        userSecurityRepository.saveAndFlush(new UserSecurityEntity("TEMP0001", "TEMP", "USER", "PASS1234", "U"));
        var acct1 = accountRepository.findById(1L).orElseThrow();
        acct1.setCurrBal(new BigDecimal("999999.99"));
        accountRepository.saveAndFlush(acct1);

        DataLoadReport restored = loaderService.cleanAndLoad(repoRoot, DataFormat.EBCDIC);
        assertEquals(first.tableRowCounts(), restored.tableRowCounts());
        assertEquals(first.monetaryTotals(), restored.monetaryTotals());
        assertEquals(first.overallChecksum(), restored.overallChecksum());
        assertFalse(userSecurityRepository.existsById("TEMP0001"));
    }

    @Test
    void skipsLowValuesPlaceholderRecordsInEbcdicAndAscii(@TempDir Path tempDir) throws IOException {
        Path repoRoot = CardDemoDataLoaderService.locateRepoRoot();
        loaderService.cleanAll();

        // Real EBCDIC DALYTRAN.PS.INIT placeholder file
        Path initFile = repoRoot.resolve("app/data/EBCDIC/AWS.M2.CARDDEMO.DALYTRAN.PS.INIT");
        CardDemoDataLoaderService.TransactionLoadResult initResult =
                loaderService.loadTransactionsFromFile(initFile, DataFormat.EBCDIC);
        assertEquals(0, initResult.loadedCount());
        assertEquals(1, initResult.skippedPlaceholderCount());
        assertEquals(0L, transactionRepository.count());

        // Synthetic ASCII file containing a LOW-VALUES placeholder line and one real transaction line
        String firstRealLine = Files.readAllLines(repoRoot.resolve("app/data/ASCII/dailytran.txt")).get(0);
        String lowValuesLine = "\u0000".repeat(350);
        Path mixedAscii = tempDir.resolve("mixed_dalytran.txt");
        Files.write(mixedAscii, List.of(lowValuesLine, firstRealLine), StandardCharsets.UTF_8);

        CardDemoDataLoaderService.TransactionLoadResult mixedResult =
                loaderService.loadTransactionsFromFile(mixedAscii, DataFormat.ASCII);
        assertEquals(1, mixedResult.loadedCount());
        assertEquals(1, mixedResult.skippedPlaceholderCount());
        assertEquals(1L, transactionRepository.count());
    }

    @Test
    void imsPendingAuthSegmentsPreserveHierarchyAndKeys() {
        Path repoRoot = CardDemoDataLoaderService.locateRepoRoot();
        loaderService.cleanAndLoad(repoRoot, DataFormat.EBCDIC);

        assertEquals(21L, pendingAuthSummaryRepository.count());
        assertEquals(202L, pendingAuthDetailRepository.count());
        assertNotNull(pendingAuthSummaryRepository.findById(1L).orElse(null));
        assertFalse(pendingAuthDetailRepository.findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(1L).isEmpty());

        Integer orphanDetails = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pending_auth_detail d "
                        + "LEFT JOIN pending_auth_summary s ON d.acct_id = s.acct_id "
                        + "WHERE s.acct_id IS NULL",
                Integer.class);
        assertEquals(0, orphanDetails);
    }

    private static void assertExpectedRowCounts(DataLoadReport report) {
        assertEquals(10L, report.rowCount(CardDemoDataLoaderService.TABLE_USRSEC));
        assertEquals(7L, report.rowCount(CardDemoDataLoaderService.TABLE_TRANTYPE));
        assertEquals(18L, report.rowCount(CardDemoDataLoaderService.TABLE_TRANCATG));
        assertEquals(51L, report.rowCount(CardDemoDataLoaderService.TABLE_DISCGRP));
        assertEquals(50L, report.rowCount(CardDemoDataLoaderService.TABLE_CUSTDAT));
        assertEquals(50L, report.rowCount(CardDemoDataLoaderService.TABLE_ACCTDAT));
        assertEquals(50L, report.rowCount(CardDemoDataLoaderService.TABLE_CARDDAT));
        assertEquals(50L, report.rowCount(CardDemoDataLoaderService.TABLE_CARDXREF));
        assertEquals(50L, report.rowCount(CardDemoDataLoaderService.TABLE_TCATBALF));
        assertEquals(300L, report.rowCount(CardDemoDataLoaderService.TABLE_TRANSACT));
        assertEquals(21L, report.rowCount(CardDemoDataLoaderService.TABLE_PENDING_AUTH_SUMMARY));
        assertEquals(202L, report.rowCount(CardDemoDataLoaderService.TABLE_PENDING_AUTH_DETAIL));
        assertEquals(859L, report.totalRows());
    }
}
