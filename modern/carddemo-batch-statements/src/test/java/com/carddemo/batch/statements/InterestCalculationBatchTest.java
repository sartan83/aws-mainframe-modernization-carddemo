package com.carddemo.batch.statements;

import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.DisclosureGroupEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.DisclosureGroupRepository;
import com.carddemo.data.repository.TransactionCategoryBalanceRepository;
import com.carddemo.data.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@SpringBootTest(classes = BatchStatementsTestApplication.class)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true",
        "spring.batch.jdbc.initialize-schema=always",
        "spring.batch.job.enabled=false"
})
class InterestCalculationBatchTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private InterestCalculationService interestCalculationService;
    @Autowired private JobLauncher jobLauncher;
    @Autowired @Qualifier("intcalcJob") private Job intcalcJob;

    @Autowired private TransactionRepository transactionRepository;
    @Autowired private TransactionCategoryBalanceRepository categoryBalanceRepository;
    @Autowired private DisclosureGroupRepository disclosureGroupRepository;
    @Autowired private CardXrefRepository cardXrefRepository;
    @Autowired private AccountRepository accountRepository;
    @Autowired private CustomerRepository customerRepository;

    @BeforeEach
    void cleanTables() {
        transactionRepository.deleteAll();
        categoryBalanceRepository.deleteAll();
        disclosureGroupRepository.deleteAll();
        cardXrefRepository.deleteAll();
        accountRepository.deleteAll();
        customerRepository.deleteAll();
    }

    @Test
    void computeMonthlyInterestMatchesCobolHalfUpRounding() {
        // 100.00 * 15.00 / 1200 = 1.25
        assertEquals(new BigDecimal("1.25"),
                InterestCalculationService.computeMonthlyInterest(new BigDecimal("100.00"), new BigDecimal("15.00")));
        // 10.00 * 15.00 / 1200 = 0.125 -> HALF_UP -> 0.13
        assertEquals(new BigDecimal("0.13"),
                InterestCalculationService.computeMonthlyInterest(new BigDecimal("10.00"), new BigDecimal("15.00")));
        // 10.00 * 14.00 / 1200 = 0.116666... -> HALF_UP -> 0.12
        assertEquals(new BigDecimal("0.12"),
                InterestCalculationService.computeMonthlyInterest(new BigDecimal("10.00"), new BigDecimal("14.00")));
        // Negative balance: -10.00 * 15.00 / 1200 = -0.125 -> HALF_UP -> -0.13
        assertEquals(new BigDecimal("-0.13"),
                InterestCalculationService.computeMonthlyInterest(new BigDecimal("-10.00"), new BigDecimal("15.00")));
    }

    @Test
    void formatDb2TimestampMatchesCobolLayout() {
        String ts = InterestCalculationService.formatDb2Timestamp(LocalDateTime.of(2022, 7, 19, 12, 34, 56, 780_000_000));
        assertEquals("2022-07-19-12.34.56.780000", ts);
        assertEquals(26, ts.length());
    }

    @Test
    void intcalcJobComputesInterestWithDefaultFallbackAndSkipsZeroRate(@TempDir Path tempDir) throws Exception {
        // Seed customers, accounts, xrefs
        seedAccount(1L, 1L, "4000000000000001", "A000000000", "1000.00", "250.00", "125.00");
        seedAccount(2L, 2L, "4000000000000002", "CUSTOMGRP ", "500.00", "80.00", "40.00");

        // Disclosure group rates:
        // Account 1 uses A000000000: (01, 1) -> 15.00%, (02, 1) -> 0.00% (zero-interest category!)
        disclosureGroupRepository.save(new DisclosureGroupEntity("A000000000", "01", 1, new BigDecimal("15.00")));
        disclosureGroupRepository.save(new DisclosureGroupEntity("A000000000", "02", 1, new BigDecimal("0.00")));
        // Account 2 has group "CUSTOMGRP " with no entry for (01, 2) -> must fall back to DEFAULT (24.00%)
        disclosureGroupRepository.save(new DisclosureGroupEntity("DEFAULT", "01", 2, new BigDecimal("24.00")));

        // Category balances:
        // Acct 1: (01, 1) bal=200.00 -> 200 * 15 / 1200 = 2.50
        // Acct 1: (02, 1) bal=300.00 -> rate 0.00 -> skipped (no tx)
        // Acct 2: (01, 2) bal=150.00 -> DEFAULT 24% -> 150 * 24 / 1200 = 3.00
        categoryBalanceRepository.save(new TransactionCategoryBalanceEntity(1L, "01", 1, new BigDecimal("200.00")));
        categoryBalanceRepository.save(new TransactionCategoryBalanceEntity(1L, "02", 1, new BigDecimal("300.00")));
        categoryBalanceRepository.save(new TransactionCategoryBalanceEntity(2L, "01", 2, new BigDecimal("150.00")));

        Path transactFile = tempDir.resolve("SYSTRAN.txt");
        JobParameters params = new JobParametersBuilder()
                .addString(BatchStatementsJobConfig.PARAM_DATE, "2022071800")
                .addString(BatchStatementsJobConfig.PARAM_TRANSACT_OUTPUT_PATH, transactFile.toString())
                .addLong("runId", System.nanoTime())
                .toJobParameters();

        JobExecution execution = jobLauncher.run(intcalcJob, params);
        assertEquals(BatchStatus.COMPLETED, execution.getStatus());

        StepExecution stepExecution = execution.getStepExecutions().iterator().next();
        assertEquals(3, stepExecution.getExecutionContext().getInt("categoryBalancesRead"));
        assertEquals(2, stepExecution.getExecutionContext().getInt("accountsUpdated"));
        assertEquals(2, stepExecution.getExecutionContext().getInt("transactionsPosted"));
        assertEquals("5.50", stepExecution.getExecutionContext().getString("totalInterestPosted"));

        // Verify posted interest transactions
        List<TransactionEntity> txs = transactionRepository.findAll();
        assertEquals(2, txs.size());
        txs.sort((a, b) -> a.getTranId().compareTo(b.getTranId()));

        TransactionEntity tx1 = txs.get(0);
        assertEquals("2022071800000001", tx1.getTranId());
        assertEquals("01", tx1.getTranTypeCd());
        assertEquals(5, tx1.getTranCatCd());
        assertEquals("System", tx1.getTranSource());
        assertEquals("Int. for a/c 00000000001", tx1.getTranDesc());
        assertEquals(new BigDecimal("2.50"), tx1.getTranAmt());
        assertEquals("4000000000000001", tx1.getTranCardNum());
        assertEquals("2022-07-19-12.00.00.000000", tx1.getTranOrigTs());
        assertEquals("2022-07-19-12.00.00.000000", tx1.getTranProcTs());

        TransactionEntity tx2 = txs.get(1);
        assertEquals("2022071800000002", tx2.getTranId());
        assertEquals("Int. for a/c 00000000002", tx2.getTranDesc());
        assertEquals(new BigDecimal("3.00"), tx2.getTranAmt());
        assertEquals("4000000000000002", tx2.getTranCardNum());

        // Verify BOTH accounts (including the last account!) updated curr_bal and reset cycle totals
        AccountEntity acct1 = accountRepository.findById(1L).orElseThrow();
        assertEquals(new BigDecimal("1002.50"), acct1.getCurrBal());
        assertEquals(new BigDecimal("0.00"), acct1.getCurrCycCredit());
        assertEquals(new BigDecimal("0.00"), acct1.getCurrCycDebit());

        AccountEntity acct2 = accountRepository.findById(2L).orElseThrow();
        assertEquals(new BigDecimal("503.00"), acct2.getCurrBal());
        assertEquals(new BigDecimal("0.00"), acct2.getCurrCycCredit());
        assertEquals(new BigDecimal("0.00"), acct2.getCurrCycDebit());

        // Verify sequential SYSTRAN output file has 2 fixed-width 350-char records
        assertTrue(Files.exists(transactFile));
        List<String> lines = Files.readAllLines(transactFile);
        assertEquals(2, lines.size());
        assertEquals(TransactionRecordCodec.RECORD_LENGTH, lines.get(0).length());
        assertEquals("2022071800000001", TransactionRecordCodec.parseAscii(lines.get(0)).getTranId());
    }

    @Test
    void multiCategoryAccountAccumulatesInterestAndUsesDefaultClockParmDate() {
        seedAccount(3L, 3L, "4000000000000003", "A000000000", "250.00", "10.00", "20.00");
        disclosureGroupRepository.save(new DisclosureGroupEntity("A000000000", "01", 1, new BigDecimal("12.00")));
        disclosureGroupRepository.save(new DisclosureGroupEntity("A000000000", "01", 2, new BigDecimal("24.00")));
        disclosureGroupRepository.save(new DisclosureGroupEntity("A000000000", "02", 1, new BigDecimal("0.00")));

        // 100.00 * 12 / 1200 = 1.00; 50.00 * 24 / 1200 = 1.00; 500.00 * 0 / 1200 -> skipped
        categoryBalanceRepository.save(new TransactionCategoryBalanceEntity(3L, "01", 1, new BigDecimal("100.00")));
        categoryBalanceRepository.save(new TransactionCategoryBalanceEntity(3L, "01", 2, new BigDecimal("50.00")));
        categoryBalanceRepository.save(new TransactionCategoryBalanceEntity(3L, "02", 1, new BigDecimal("500.00")));

        InterestCalculationResult result = interestCalculationService.calculateMonthlyInterest();
        assertEquals(3, result.categoryBalancesRead());
        assertEquals(1, result.accountsUpdated());
        assertEquals(2, result.transactionsPosted());
        assertEquals(new BigDecimal("2.00"), result.totalInterestPosted());
        assertEquals("2022071900000001", result.postedTransactions().get(0).getTranId());
        assertEquals("2022071900000002", result.postedTransactions().get(1).getTranId());

        AccountEntity updated = accountRepository.findById(3L).orElseThrow();
        assertEquals(new BigDecimal("252.00"), updated.getCurrBal());
        assertEquals(new BigDecimal("0.00"), updated.getCurrCycCredit());
        assertEquals(new BigDecimal("0.00"), updated.getCurrCycDebit());
    }

    @Test
    void missingDefaultDisclosureGroupThrowsIllegalStateException() {
        seedAccount(10L, 10L, "4000000000000010", "UNKNOWNGRP", "100.00", "0.00", "0.00");
        categoryBalanceRepository.save(new TransactionCategoryBalanceEntity(10L, "01", 9, new BigDecimal("50.00")));

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> interestCalculationService.calculateMonthlyInterest("2022071800")
        );
        assertTrue(ex.getMessage().contains("DEFAULT"));
    }

    private void seedAccount(
            long custId,
            long acctId,
            String cardNum,
            String groupId,
            String currBal,
            String cycCredit,
            String cycDebit
    ) {
        CustomerEntity cust = new CustomerEntity();
        cust.setCustId(custId);
        cust.setFirstName("Test");
        cust.setLastName("User" + custId);
        customerRepository.save(cust);

        AccountEntity acct = new AccountEntity();
        acct.setAcctId(acctId);
        acct.setActiveStatus("Y");
        acct.setCurrBal(new BigDecimal(currBal));
        acct.setCreditLimit(new BigDecimal("5000.00"));
        acct.setCashCreditLimit(new BigDecimal("1000.00"));
        acct.setCurrCycCredit(new BigDecimal(cycCredit));
        acct.setCurrCycDebit(new BigDecimal(cycDebit));
        acct.setGroupId(groupId);
        accountRepository.save(acct);

        cardXrefRepository.save(new CardXrefEntity(cardNum, custId, acctId));
    }
}
