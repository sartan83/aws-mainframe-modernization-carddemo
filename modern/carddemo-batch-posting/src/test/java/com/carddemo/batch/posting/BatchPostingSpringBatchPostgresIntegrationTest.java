package com.carddemo.batch.posting;

import com.carddemo.batch.posting.config.BatchPostingJobConfig;
import com.carddemo.batch.posting.io.FixedWidthRecordIo;
import com.carddemo.batch.posting.model.RejectedTransaction;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.CustomerRecordCodec;
import com.carddemo.data.codec.TransactionCategoryBalanceRecordCodec;
import com.carddemo.data.codec.TransactionCategoryRecordCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.codec.TransactionReportRecordCodec;
import com.carddemo.data.codec.TransactionTypeRecordCodec;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.TransactionCategoryBalanceRepository;
import com.carddemo.data.repository.TransactionCategoryRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.data.repository.TransactionTypeRepository;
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
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@SpringBootTest(classes = BatchPostingTestApplication.class)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true",
        "spring.batch.jdbc.initialize-schema=always",
        "spring.batch.job.enabled=false"
})
class BatchPostingSpringBatchPostgresIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired ApplicationContext applicationContext;
    @Autowired JobLauncher jobLauncher;
    @Autowired @Qualifier(BatchPostingJobConfig.JOB_POSTTRAN) Job posttranJob;
    @Autowired @Qualifier(BatchPostingJobConfig.JOB_TRANREPT) Job tranreptJob;
    @Autowired @Qualifier(BatchPostingJobConfig.JOB_TRANBKP) Job tranbkpJob;
    @Autowired @Qualifier(BatchPostingJobConfig.JOB_COMBTRAN) Job combtranJob;

    @Autowired CustomerRepository customerRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired CardXrefRepository cardXrefRepository;
    @Autowired TransactionCategoryBalanceRepository tcatbalRepository;
    @Autowired TransactionTypeRepository transactionTypeRepository;
    @Autowired TransactionCategoryRepository transactionCategoryRepository;
    @Autowired TransactionRepository transactionRepository;

    @TempDir
    Path tempDir;

    private Path asciiDataDir;

    @BeforeEach
    void seedFromAsciiDatasets() throws Exception {
        Path repoRoot = findRepoRoot();
        asciiDataDir = repoRoot.resolve("app/data/ASCII");

        transactionRepository.deleteAllInBatch();
        tcatbalRepository.deleteAllInBatch();
        cardXrefRepository.deleteAllInBatch();
        accountRepository.deleteAllInBatch();
        customerRepository.deleteAllInBatch();
        transactionCategoryRepository.deleteAllInBatch();
        transactionTypeRepository.deleteAllInBatch();

        for (String line : FixedWidthRecordIo.readRecords(asciiDataDir.resolve("custdata.txt"), CustomerRecordCodec.RECORD_LENGTH)) {
            customerRepository.save(CustomerRecordCodec.parseAscii(line));
        }
        for (String line : FixedWidthRecordIo.readRecords(asciiDataDir.resolve("acctdata.txt"), AccountRecordCodec.RECORD_LENGTH)) {
            accountRepository.save(AccountRecordCodec.parseAscii(line));
        }
        for (String line : FixedWidthRecordIo.readRecords(asciiDataDir.resolve("cardxref.txt"), CardXrefRecordCodec.RECORD_LENGTH)) {
            cardXrefRepository.save(CardXrefRecordCodec.parseAscii(line));
        }
        for (String line : FixedWidthRecordIo.readRecords(asciiDataDir.resolve("tcatbal.txt"), TransactionCategoryBalanceRecordCodec.RECORD_LENGTH)) {
            tcatbalRepository.save(TransactionCategoryBalanceRecordCodec.parseAscii(line));
        }
        for (String line : FixedWidthRecordIo.readRecords(asciiDataDir.resolve("trantype.txt"), TransactionTypeRecordCodec.RECORD_LENGTH)) {
            transactionTypeRepository.save(TransactionTypeRecordCodec.parseAscii(line));
        }
        for (String line : FixedWidthRecordIo.readRecords(asciiDataDir.resolve("trancatg.txt"), TransactionCategoryRecordCodec.RECORD_LENGTH)) {
            transactionCategoryRepository.save(TransactionCategoryRecordCodec.parseAscii(line));
        }
    }

    @Test
    void exposesAllFourSpringBatchJobBeansByExpectedNames() {
        assertNotNull(applicationContext.getBean("tranbkpJob", Job.class));
        assertNotNull(applicationContext.getBean("combtranJob", Job.class));
        assertNotNull(applicationContext.getBean("posttranJob", Job.class));
        assertNotNull(applicationContext.getBean("tranreptJob", Job.class));
    }

    @Test
    void runsFullPostingReportingBackupAndCombineLifecycleOnPostgres() throws Exception {
        // 1. POSTTRAN (CBTRN02C)
        Path rejectsFile = tempDir.resolve("DALYREJS.seq");
        JobParameters postParams = new JobParametersBuilder()
                .addString("dailyTranFile", asciiDataDir.resolve("dailytran.txt").toString())
                .addString("rejectsFile", rejectsFile.toString())
                .addLong("runId", 1L)
                .toJobParameters();

        JobExecution postExec = jobLauncher.run(posttranJob, postParams);
        assertEquals(BatchStatus.COMPLETED, postExec.getStatus());
        StepExecution postStep = postExec.getStepExecutions().iterator().next();
        assertEquals(300, postStep.getExecutionContext().getInt("processedCount"));
        assertEquals(262, postStep.getExecutionContext().getInt("postedCount"));
        assertEquals(38, postStep.getExecutionContext().getInt("rejectedCount"));
        assertEquals(4, postStep.getExecutionContext().getInt("returnCode"));
        assertEquals(262L, transactionRepository.count());
        assertEquals(38L * RejectedTransaction.RECORD_LENGTH, Files.size(rejectsFile));
        assertEquals(100L, tcatbalRepository.count());

        // 2. TRANREPT (CBTRN03C)
        Path reportFile = tempDir.resolve("TRANREPT.seq");
        JobParameters reptParams = new JobParametersBuilder()
                .addString("startDate", "2022-01-01")
                .addString("endDate", "2022-12-31")
                .addString("reportFile", reportFile.toString())
                .addLong("runId", 2L)
                .toJobParameters();

        JobExecution reptExec = jobLauncher.run(tranreptJob, reptParams);
        assertEquals(BatchStatus.COMPLETED, reptExec.getStatus());
        StepExecution reptStep = reptExec.getStepExecutions().iterator().next();
        assertEquals(262, reptStep.getExecutionContext().getInt("transactionCount"));
        assertEquals(451, reptStep.getExecutionContext().getInt("lineCount"));
        assertEquals("78720.36", reptStep.getExecutionContext().getString("grandTotal"));
        assertEquals(451L * TransactionReportRecordCodec.LINE_LENGTH, Files.size(reportFile));

        // 3. TRANBKP (REPRO + DELETE/DEFINE)
        Path backupFile = tempDir.resolve("TRANSACT.BKUP.txt");
        JobParameters bkpParams = new JobParametersBuilder()
                .addString("backupFile", backupFile.toString())
                .addString("deleteAfterBackup", "true")
                .addLong("runId", 3L)
                .toJobParameters();

        JobExecution bkpExec = jobLauncher.run(tranbkpJob, bkpParams);
        assertEquals(BatchStatus.COMPLETED, bkpExec.getStatus());
        StepExecution bkpStep = bkpExec.getStepExecutions().iterator().next();
        assertEquals(262, bkpStep.getExecutionContext().getInt("backedUpCount"));
        assertEquals(262, bkpStep.getExecutionContext().getInt("deletedCount"));
        assertEquals(0L, transactionRepository.count());
        assertEquals(262, FixedWidthRecordIo.readRecords(backupFile, TransactionRecordCodec.RECORD_LENGTH).size());

        // 4. COMBTRAN (SORT BKUP + SYSTRAN by TRAN-ID, REPRO back to transact)
        Path sysTranFile = tempDir.resolve("SYSTRAN.txt");
        TransactionEntity sys1 = new TransactionEntity();
        sys1.setTranId("0000000000000001");
        sys1.setTranTypeCd("01");
        sys1.setTranCatCd(5);
        sys1.setTranSource("SYSTEM");
        sys1.setTranDesc("Int. for a/c 00000000001");
        sys1.setTranAmt(new BigDecimal("12.34"));
        sys1.setTranCardNum("4859452612877065");
        sys1.setTranOrigTs("2022-07-19-12.00.00.000000");
        sys1.setTranProcTs("2022-07-19-12.00.00.000000");

        TransactionEntity sys2 = new TransactionEntity();
        sys2.setTranId("9999999999999999");
        sys2.setTranTypeCd("01");
        sys2.setTranCatCd(5);
        sys2.setTranSource("SYSTEM");
        sys2.setTranDesc("Int. for a/c 00000000002");
        sys2.setTranAmt(new BigDecimal("5.67"));
        sys2.setTranCardNum("0927987108636232");
        sys2.setTranOrigTs("2022-07-19-12.00.00.000000");
        sys2.setTranProcTs("2022-07-19-12.00.00.000000");

        FixedWidthRecordIo.writeLineSequential(sysTranFile, List.of(
                TransactionRecordCodec.formatAscii(sys2),
                TransactionRecordCodec.formatAscii(sys1)
        ), TransactionRecordCodec.RECORD_LENGTH);

        Path combinedFile = tempDir.resolve("TRANSACT.COMBINED.txt");
        JobParameters combParams = new JobParametersBuilder()
                .addString("backupFile", backupFile.toString())
                .addString("sysTranFile", sysTranFile.toString())
                .addString("combinedFile", combinedFile.toString())
                .addString("loadToDatabase", "true")
                .addLong("runId", 4L)
                .toJobParameters();

        JobExecution combExec = jobLauncher.run(combtranJob, combParams);
        assertEquals(BatchStatus.COMPLETED, combExec.getStatus());
        StepExecution combStep = combExec.getStepExecutions().iterator().next();
        assertEquals(262, combStep.getExecutionContext().getInt("backupInputCount"));
        assertEquals(2, combStep.getExecutionContext().getInt("dailyInputCount"));
        assertEquals(264, combStep.getExecutionContext().getInt("combinedCount"));
        assertEquals(264, combStep.getExecutionContext().getInt("loadedToDatabaseCount"));
        assertEquals(264L, transactionRepository.count());

        List<String> combinedLines = FixedWidthRecordIo.readRecords(combinedFile, TransactionRecordCodec.RECORD_LENGTH);
        assertEquals(264, combinedLines.size());
        assertEquals("0000000000000001", TransactionRecordCodec.parseAscii(combinedLines.getFirst()).getTranId());
        assertEquals("9999999999999999", TransactionRecordCodec.parseAscii(combinedLines.getLast()).getTranId());
        for (int i = 1; i < combinedLines.size(); i++) {
            String prev = combinedLines.get(i - 1).substring(0, 16);
            String curr = combinedLines.get(i).substring(0, 16);
            assertTrue(prev.compareTo(curr) <= 0, "Combined file must be sorted by tran_id ascending");
        }
    }

    private static Path findRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("app/data/ASCII"))) {
            dir = dir.getParent();
        }
        assertNotNull(dir, "Could not locate repository root containing app/data/ASCII");
        return dir;
    }
}
