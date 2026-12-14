package com.carddemo.batch.readers.job;

import com.carddemo.batch.readers.model.AccountDumpResult;
import com.carddemo.batch.readers.model.CardDumpResult;
import com.carddemo.batch.readers.model.CardXrefDumpResult;
import com.carddemo.batch.readers.model.CustomerDumpResult;
import com.carddemo.batch.readers.model.DailyTranVerifyResult;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.batch.readers.model.TranCatBalPrintResult;
import com.carddemo.batch.readers.service.AccountReaderService;
import com.carddemo.batch.readers.service.CardReaderService;
import com.carddemo.batch.readers.service.CardXrefReaderService;
import com.carddemo.batch.readers.service.CustomerReaderService;
import com.carddemo.batch.readers.service.DailyTransactionVerifierService;
import com.carddemo.batch.readers.service.PrintCategoryBalanceService;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.file.Path;

/**
 * Spring Batch {@link Job} beans for the Core File Reader and Print/Utility batch programs:
 * {@code readacctJob}, {@code readcardJob}, {@code readxrefJob}, {@code readcustJob},
 * {@code cbtrn01cJob}, and {@code prtcatblJob}.
 */
@Configuration
public class BatchReadersJobConfig {

    public static final String PARAM_MODE = "mode";
    public static final String PARAM_INPUT_FILE = "inputFile";
    public static final String PARAM_OUTPUT_FILE = "outputFile";
    public static final String PARAM_OUT_FILE = "outFile";
    public static final String PARAM_ARRY_FILE = "arryFile";
    public static final String PARAM_VBRC_FILE = "vbrcFile";
    public static final String PARAM_EBCDIC_OUTPUT = "ebcdicOutput";
    public static final String PARAM_XREF_FILE = "xrefFile";
    public static final String PARAM_ACCT_FILE = "acctFile";
    public static final String PARAM_BACKUP_FILE = "backupFile";
    public static final String PARAM_REPORT_FILE = "reportFile";
    public static final String PARAM_EBCDIC_BACKUP = "ebcdicBackup";

    public static final String CTX_RECORDS_READ = "recordsRead";
    public static final String CTX_VBRC_RECORDS_WRITTEN = "vbrcRecordsWritten";
    public static final String CTX_VERIFIED_COUNT = "verifiedCount";
    public static final String CTX_MISSING_XREF_COUNT = "missingXrefCount";
    public static final String CTX_MISSING_ACCOUNT_COUNT = "missingAccountCount";
    public static final String CTX_SKIPPED_LOW_VALUES_COUNT = "skippedLowValuesCount";

    @Bean("readacctJob")
    public Job readacctJob(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            AccountReaderService service) {
        Step step = new StepBuilder("readacctStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    DataSourceMode mode = DataSourceMode.fromParameter(params.getString(PARAM_MODE));
                    boolean ebcdicOut = parseBoolean(params.getString(PARAM_EBCDIC_OUTPUT), true);
                    AccountDumpResult result = service.readAndDump(
                            mode,
                            optionalPath(params, PARAM_INPUT_FILE),
                            optionalPath(params, PARAM_OUT_FILE),
                            optionalPath(params, PARAM_ARRY_FILE),
                            optionalPath(params, PARAM_VBRC_FILE),
                            optionalPath(params, PARAM_OUTPUT_FILE),
                            ebcdicOut);
                    ExecutionContext jobCtx = chunkContext.getStepContext().getStepExecution()
                            .getJobExecution().getExecutionContext();
                    jobCtx.putInt(CTX_RECORDS_READ, result.recordsRead());
                    jobCtx.putInt(CTX_VBRC_RECORDS_WRITTEN, result.vbrcRecordsWritten());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
        return new JobBuilder("readacctJob", jobRepository).start(step).build();
    }

    @Bean("readcardJob")
    public Job readcardJob(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            CardReaderService service) {
        Step step = new StepBuilder("readcardStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    DataSourceMode mode = DataSourceMode.fromParameter(params.getString(PARAM_MODE));
                    CardDumpResult result = service.readAndDump(
                            mode,
                            optionalPath(params, PARAM_INPUT_FILE),
                            optionalPath(params, PARAM_OUTPUT_FILE));
                    chunkContext.getStepContext().getStepExecution().getJobExecution().getExecutionContext()
                            .putInt(CTX_RECORDS_READ, result.recordsRead());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
        return new JobBuilder("readcardJob", jobRepository).start(step).build();
    }

    @Bean("readxrefJob")
    public Job readxrefJob(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            CardXrefReaderService service) {
        Step step = new StepBuilder("readxrefStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    DataSourceMode mode = DataSourceMode.fromParameter(params.getString(PARAM_MODE));
                    CardXrefDumpResult result = service.readAndDump(
                            mode,
                            optionalPath(params, PARAM_INPUT_FILE),
                            optionalPath(params, PARAM_OUTPUT_FILE));
                    chunkContext.getStepContext().getStepExecution().getJobExecution().getExecutionContext()
                            .putInt(CTX_RECORDS_READ, result.recordsRead());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
        return new JobBuilder("readxrefJob", jobRepository).start(step).build();
    }

    @Bean("readcustJob")
    public Job readcustJob(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            CustomerReaderService service) {
        Step step = new StepBuilder("readcustStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    DataSourceMode mode = DataSourceMode.fromParameter(params.getString(PARAM_MODE));
                    CustomerDumpResult result = service.readAndDump(
                            mode,
                            optionalPath(params, PARAM_INPUT_FILE),
                            optionalPath(params, PARAM_OUTPUT_FILE));
                    chunkContext.getStepContext().getStepExecution().getJobExecution().getExecutionContext()
                            .putInt(CTX_RECORDS_READ, result.recordsRead());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
        return new JobBuilder("readcustJob", jobRepository).start(step).build();
    }

    @Bean("cbtrn01cJob")
    public Job cbtrn01cJob(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            DailyTransactionVerifierService service) {
        Step step = new StepBuilder("cbtrn01cStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    DataSourceMode mode = DataSourceMode.fromParameter(params.getString(PARAM_MODE));
                    DailyTranVerifyResult result = service.verify(
                            mode,
                            optionalPath(params, PARAM_INPUT_FILE),
                            optionalPath(params, PARAM_XREF_FILE),
                            optionalPath(params, PARAM_ACCT_FILE),
                            optionalPath(params, PARAM_OUTPUT_FILE));
                    ExecutionContext jobCtx = chunkContext.getStepContext().getStepExecution()
                            .getJobExecution().getExecutionContext();
                    jobCtx.putInt(CTX_RECORDS_READ, result.recordsRead());
                    jobCtx.putInt(CTX_VERIFIED_COUNT, result.verifiedCount());
                    jobCtx.putInt(CTX_MISSING_XREF_COUNT, result.missingXrefCount());
                    jobCtx.putInt(CTX_MISSING_ACCOUNT_COUNT, result.missingAccountCount());
                    jobCtx.putInt(CTX_SKIPPED_LOW_VALUES_COUNT, result.skippedLowValuesCount());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
        return new JobBuilder("cbtrn01cJob", jobRepository).start(step).build();
    }

    @Bean("prtcatblJob")
    public Job prtcatblJob(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            PrintCategoryBalanceService service) {
        Step step = new StepBuilder("prtcatblStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    DataSourceMode mode = DataSourceMode.fromParameter(params.getString(PARAM_MODE));
                    boolean ebcdicBackup = parseBoolean(params.getString(PARAM_EBCDIC_BACKUP), false);
                    TranCatBalPrintResult result = service.printCategoryBalances(
                            mode,
                            optionalPath(params, PARAM_INPUT_FILE),
                            optionalPath(params, PARAM_BACKUP_FILE),
                            optionalPath(params, PARAM_REPORT_FILE),
                            ebcdicBackup);
                    chunkContext.getStepContext().getStepExecution().getJobExecution().getExecutionContext()
                            .putInt(CTX_RECORDS_READ, result.recordsRead());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
        return new JobBuilder("prtcatblJob", jobRepository).start(step).build();
    }

    private static Path optionalPath(JobParameters params, String key) {
        String value = params.getString(key);
        if (value == null || value.isBlank()) {
            return null;
        }
        return Path.of(value);
    }

    private static boolean parseBoolean(String value, boolean defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return Boolean.parseBoolean(value.trim());
    }
}
