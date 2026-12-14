package com.carddemo.batch.readers;

import com.carddemo.batch.readers.job.BatchReadersJobConfig;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.batch.readers.model.DatasetType;
import com.carddemo.batch.readers.model.ReproResult;
import com.carddemo.batch.readers.service.ReproUtilityService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@SpringBootTest(classes = CardDemoBatchReadersTestApplication.class)
@TestPropertySource(properties = {
        "spring.batch.job.enabled=false",
        "spring.batch.jdbc.initialize-schema=always",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true"
})
class BatchReadersSpringBatchIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static Path asciiDir;

    @Autowired JobLauncher jobLauncher;
    @Autowired ReproUtilityService reproUtilityService;

    @Autowired @Qualifier("readacctJob") Job readacctJob;
    @Autowired @Qualifier("readcardJob") Job readcardJob;
    @Autowired @Qualifier("readxrefJob") Job readxrefJob;
    @Autowired @Qualifier("readcustJob") Job readcustJob;
    @Autowired @Qualifier("cbtrn01cJob") Job cbtrn01cJob;
    @Autowired @Qualifier("prtcatblJob") Job prtcatblJob;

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
    void allSixSpringBatchJobsRunInPostgresAndFileModesWithReproRoundTrip(@TempDir Path tempDir) throws Exception {
        // Load all 6 datasets into PostgreSQL using REPRO utility
        assertEquals(50, reproUtilityService.loadToPostgres(DatasetType.CUSTDAT, asciiDir.resolve("custdata.txt"), DataSourceMode.ASCII_FILE).recordsCopied());
        assertEquals(50, reproUtilityService.loadToPostgres(DatasetType.ACCTDAT, asciiDir.resolve("acctdata.txt"), DataSourceMode.ASCII_FILE).recordsCopied());
        assertEquals(50, reproUtilityService.loadToPostgres(DatasetType.CARDDAT, asciiDir.resolve("carddata.txt"), DataSourceMode.ASCII_FILE).recordsCopied());
        assertEquals(50, reproUtilityService.loadToPostgres(DatasetType.CARDXREF, asciiDir.resolve("cardxref.txt"), DataSourceMode.ASCII_FILE).recordsCopied());
        assertEquals(300, reproUtilityService.loadToPostgres(DatasetType.TRANSACT, asciiDir.resolve("dailytran.txt"), DataSourceMode.ASCII_FILE).recordsCopied());
        assertEquals(50, reproUtilityService.loadToPostgres(DatasetType.TCATBALF, asciiDir.resolve("tcatbal.txt"), DataSourceMode.ASCII_FILE).recordsCopied());

        // 1. readacctJob (POSTGRES mode)
        Path outFile = tempDir.resolve("pg_acct.pscomp");
        Path arryFile = tempDir.resolve("pg_acct.arryps");
        Path vbrcFile = tempDir.resolve("pg_acct.vbps");
        JobExecution readacctExec = jobLauncher.run(readacctJob, new JobParametersBuilder()
                .addString(BatchReadersJobConfig.PARAM_MODE, DataSourceMode.POSTGRES.name())
                .addString(BatchReadersJobConfig.PARAM_OUT_FILE, outFile.toString())
                .addString(BatchReadersJobConfig.PARAM_ARRY_FILE, arryFile.toString())
                .addString(BatchReadersJobConfig.PARAM_VBRC_FILE, vbrcFile.toString())
                .addLong("run.id", 1L)
                .toJobParameters());
        assertEquals(BatchStatus.COMPLETED, readacctExec.getStatus());
        assertEquals(50, readacctExec.getExecutionContext().getInt(BatchReadersJobConfig.CTX_RECORDS_READ));
        assertEquals(100, readacctExec.getExecutionContext().getInt(BatchReadersJobConfig.CTX_VBRC_RECORDS_WRITTEN));
        assertEquals(50L * 107L, Files.size(outFile));
        assertEquals(50L * 110L, Files.size(arryFile));

        // 2. readcardJob (POSTGRES mode)
        Path cardOut = tempDir.resolve("pg_card.sysout.txt");
        JobExecution readcardExec = jobLauncher.run(readcardJob, new JobParametersBuilder()
                .addString(BatchReadersJobConfig.PARAM_MODE, DataSourceMode.POSTGRES.name())
                .addString(BatchReadersJobConfig.PARAM_OUTPUT_FILE, cardOut.toString())
                .addLong("run.id", 2L)
                .toJobParameters());
        assertEquals(BatchStatus.COMPLETED, readcardExec.getStatus());
        assertEquals(50, readcardExec.getExecutionContext().getInt(BatchReadersJobConfig.CTX_RECORDS_READ));
        assertEquals(52, Files.readAllLines(cardOut).size());

        // 3. readxrefJob (POSTGRES mode)
        JobExecution readxrefExec = jobLauncher.run(readxrefJob, new JobParametersBuilder()
                .addString(BatchReadersJobConfig.PARAM_MODE, DataSourceMode.POSTGRES.name())
                .addLong("run.id", 3L)
                .toJobParameters());
        assertEquals(BatchStatus.COMPLETED, readxrefExec.getStatus());
        assertEquals(50, readxrefExec.getExecutionContext().getInt(BatchReadersJobConfig.CTX_RECORDS_READ));

        // 4. readcustJob (POSTGRES mode)
        JobExecution readcustExec = jobLauncher.run(readcustJob, new JobParametersBuilder()
                .addString(BatchReadersJobConfig.PARAM_MODE, DataSourceMode.POSTGRES.name())
                .addLong("run.id", 4L)
                .toJobParameters());
        assertEquals(BatchStatus.COMPLETED, readcustExec.getStatus());
        assertEquals(50, readcustExec.getExecutionContext().getInt(BatchReadersJobConfig.CTX_RECORDS_READ));

        // 5. cbtrn01cJob (POSTGRES mode)
        Path trnOut = tempDir.resolve("pg_cbtrn01c.sysout.txt");
        JobExecution cbtrnExec = jobLauncher.run(cbtrn01cJob, new JobParametersBuilder()
                .addString(BatchReadersJobConfig.PARAM_MODE, DataSourceMode.POSTGRES.name())
                .addString(BatchReadersJobConfig.PARAM_OUTPUT_FILE, trnOut.toString())
                .addLong("run.id", 5L)
                .toJobParameters());
        assertEquals(BatchStatus.COMPLETED, cbtrnExec.getStatus());
        assertEquals(300, cbtrnExec.getExecutionContext().getInt(BatchReadersJobConfig.CTX_RECORDS_READ));
        assertTrue(cbtrnExec.getExecutionContext().getInt(BatchReadersJobConfig.CTX_VERIFIED_COUNT) > 0);
        assertTrue(Files.exists(trnOut));

        // 6. prtcatblJob (POSTGRES mode + ASCII_FILE mode)
        Path pgReport = tempDir.resolve("pg_tcatbalf.rept");
        Path pgBackup = tempDir.resolve("pg_tcatbalf.bkup");
        JobExecution prtPgExec = jobLauncher.run(prtcatblJob, new JobParametersBuilder()
                .addString(BatchReadersJobConfig.PARAM_MODE, DataSourceMode.POSTGRES.name())
                .addString(BatchReadersJobConfig.PARAM_BACKUP_FILE, pgBackup.toString())
                .addString(BatchReadersJobConfig.PARAM_REPORT_FILE, pgReport.toString())
                .addLong("run.id", 6L)
                .toJobParameters());
        assertEquals(BatchStatus.COMPLETED, prtPgExec.getStatus());
        assertEquals(50, prtPgExec.getExecutionContext().getInt(BatchReadersJobConfig.CTX_RECORDS_READ));

        Path fileReport = tempDir.resolve("file_tcatbalf.rept");
        JobParameters fileParams = new JobParametersBuilder()
                .addString(BatchReadersJobConfig.PARAM_MODE, DataSourceMode.ASCII_FILE.name())
                .addString(BatchReadersJobConfig.PARAM_INPUT_FILE, asciiDir.resolve("tcatbal.txt").toString())
                .addString(BatchReadersJobConfig.PARAM_REPORT_FILE, fileReport.toString())
                .addLong("run.id", 7L)
                .toJobParameters();
        JobExecution prtFileExec = jobLauncher.run(prtcatblJob, fileParams);
        assertEquals(BatchStatus.COMPLETED, prtFileExec.getStatus());
        assertEquals(Files.readAllLines(pgReport), Files.readAllLines(fileReport));

        // 7. REPRO unload from PostgreSQL to EBCDIC and ASCII files
        Path unloadedAcctEbcdic = tempDir.resolve("unload_acct.ebcdic");
        ReproResult unloadRes = reproUtilityService.unloadFromPostgres(
                DatasetType.ACCTDAT, unloadedAcctEbcdic, DataSourceMode.EBCDIC_FILE);
        assertEquals(50, unloadRes.recordsCopied());
        assertEquals(50L * 300L, Files.size(unloadedAcctEbcdic));

        // Run readacctJob directly against the EBCDIC unload file
        JobExecution ebcdicReadacct = jobLauncher.run(readacctJob, new JobParametersBuilder()
                .addString(BatchReadersJobConfig.PARAM_MODE, DataSourceMode.EBCDIC_FILE.name())
                .addString(BatchReadersJobConfig.PARAM_INPUT_FILE, unloadedAcctEbcdic.toString())
                .addLong("run.id", 8L)
                .toJobParameters());
        assertEquals(BatchStatus.COMPLETED, ebcdicReadacct.getStatus());
        assertEquals(50, ebcdicReadacct.getExecutionContext().getInt(BatchReadersJobConfig.CTX_RECORDS_READ));
    }
}
