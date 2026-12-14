package com.carddemo.batch.posting.config;

import com.carddemo.batch.posting.io.FixedWidthRecordIo;
import com.carddemo.batch.posting.model.CombTranResult;
import com.carddemo.batch.posting.model.PostTranResult;
import com.carddemo.batch.posting.model.TranBkpResult;
import com.carddemo.batch.posting.model.TranReptResult;
import com.carddemo.batch.posting.service.CombineTransactionsService;
import com.carddemo.batch.posting.service.DailyTransactionPostingService;
import com.carddemo.batch.posting.service.TransactionBackupService;
import com.carddemo.batch.posting.service.TransactionReportService;
import com.carddemo.data.codec.EbcdicCodec;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.file.Path;
import java.util.List;

/**
 * Spring Batch {@link Job} definitions for Daily Transaction Posting and Reporting:
 * <ul>
 *     <li>{@code tranbkpJob} ({@code TRANBKP.jcl})</li>
 *     <li>{@code combtranJob} ({@code COMBTRAN.jcl})</li>
 *     <li>{@code posttranJob} ({@code POSTTRAN.jcl} / {@code CBTRN02C.cbl})</li>
 *     <li>{@code tranreptJob} ({@code TRANREPT.jcl} / {@code CBTRN03C.cbl})</li>
 * </ul>
 */
@Configuration
@EntityScan(basePackages = "com.carddemo.data.entity")
@EnableJpaRepositories(basePackages = "com.carddemo.data.repository")
public class BatchPostingJobConfig {

    public static final String JOB_TRANBKP = "tranbkpJob";
    public static final String JOB_COMBTRAN = "combtranJob";
    public static final String JOB_POSTTRAN = "posttranJob";
    public static final String JOB_TRANREPT = "tranreptJob";

    @Bean(JOB_TRANBKP)
    public Job tranbkpJob(JobRepository jobRepository, Step tranbkpStep) {
        return new JobBuilder(JOB_TRANBKP, jobRepository)
                .start(tranbkpStep)
                .build();
    }

    @Bean
    public Step tranbkpStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            TransactionBackupService backupService) {
        return new StepBuilder("tranbkpStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = contribution.getStepExecution().getJobParameters();
                    String backupFileParam = params.getString("backupFile");
                    if (backupFileParam == null || backupFileParam.isBlank()) {
                        throw new IllegalArgumentException("Job parameter 'backupFile' is required for tranbkpJob");
                    }
                    boolean deleteAfterBackup = Boolean.parseBoolean(params.getString("deleteAfterBackup", "false"));

                    TranBkpResult result = backupService.backupTransactions(
                            Path.of(backupFileParam), deleteAfterBackup);

                    ExecutionContext ctx = contribution.getStepExecution().getExecutionContext();
                    ctx.putInt("backedUpCount", result.backedUpCount());
                    ctx.putInt("deletedCount", result.deletedCount());
                    ctx.putString("backupFile", result.backupFile().toString());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }

    @Bean(JOB_COMBTRAN)
    public Job combtranJob(JobRepository jobRepository, Step combtranStep) {
        return new JobBuilder(JOB_COMBTRAN, jobRepository)
                .start(combtranStep)
                .build();
    }

    @Bean
    public Step combtranStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            CombineTransactionsService combineService) {
        return new StepBuilder("combtranStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = contribution.getStepExecution().getJobParameters();
                    Path backupFile = optionalPath(params.getString("backupFile"));
                    String dailyParam = params.getString("dailyTranFile");
                    if (dailyParam == null || dailyParam.isBlank()) {
                        dailyParam = params.getString("sysTranFile");
                    }
                    Path dailyOrSysTranFile = optionalPath(dailyParam);
                    Path combinedFile = optionalPath(params.getString("combinedFile"));
                    boolean loadToDatabase = Boolean.parseBoolean(params.getString("loadToDatabase", "true"));

                    CombTranResult result = combineService.combineTransactions(
                            backupFile, dailyOrSysTranFile, combinedFile, loadToDatabase);

                    ExecutionContext ctx = contribution.getStepExecution().getExecutionContext();
                    ctx.putInt("backupInputCount", result.backupInputCount());
                    ctx.putInt("dailyInputCount", result.dailyInputCount());
                    ctx.putInt("combinedCount", result.combinedCount());
                    ctx.putInt("loadedToDatabaseCount", result.loadedToDatabaseCount());
                    if (result.combinedFile() != null) {
                        ctx.putString("combinedFile", result.combinedFile().toString());
                    }
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }

    @Bean(JOB_POSTTRAN)
    public Job posttranJob(JobRepository jobRepository, Step posttranStep) {
        return new JobBuilder(JOB_POSTTRAN, jobRepository)
                .start(posttranStep)
                .build();
    }

    @Bean
    public Step posttranStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            DailyTransactionPostingService postingService) {
        return new StepBuilder("posttranStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = contribution.getStepExecution().getJobParameters();
                    String dailyTranFileParam = params.getString("dailyTranFile");
                    if (dailyTranFileParam == null || dailyTranFileParam.isBlank()) {
                        throw new IllegalArgumentException("Job parameter 'dailyTranFile' is required for posttranJob");
                    }
                    Path rejectsFile = optionalPath(params.getString("rejectsFile"));

                    PostTranResult result = postingService.postDailyTransactions(
                            Path.of(dailyTranFileParam), rejectsFile);

                    ExecutionContext ctx = contribution.getStepExecution().getExecutionContext();
                    ctx.putInt("processedCount", result.processedCount());
                    ctx.putInt("postedCount", result.postedCount());
                    ctx.putInt("rejectedCount", result.rejectedCount());
                    ctx.putInt("returnCode", result.returnCode());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }

    @Bean(JOB_TRANREPT)
    public Job tranreptJob(JobRepository jobRepository, Step tranreptStep) {
        return new JobBuilder(JOB_TRANREPT, jobRepository)
                .start(tranreptStep)
                .build();
    }

    @Bean
    public Step tranreptStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            TransactionReportService reportService) {
        return new StepBuilder("tranreptStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = contribution.getStepExecution().getJobParameters();
                    String startDate = params.getString("startDate");
                    String endDate = params.getString("endDate");
                    Path dateParmFile = optionalPath(params.getString("dateParmFile"));
                    if ((startDate == null || startDate.isBlank() || endDate == null || endDate.isBlank())
                            && dateParmFile != null) {
                        List<String> parmLines = FixedWidthRecordIo.readRecords(
                                dateParmFile, TransactionReportService.DATEPARM_RECORD_LENGTH);
                        if (!parmLines.isEmpty()) {
                            String parm = parmLines.getFirst();
                            startDate = EbcdicCodec.slice(parm, 0, 10);
                            endDate = EbcdicCodec.slice(parm, 11, 10);
                        }
                    }
                    if (startDate == null || startDate.isBlank()) {
                        startDate = "0000-01-01";
                    }
                    if (endDate == null || endDate.isBlank()) {
                        endDate = "9999-12-31";
                    }
                    Path reportFile = optionalPath(params.getString("reportFile"));

                    TranReptResult result = reportService.generateReport(startDate, endDate, reportFile);

                    ExecutionContext ctx = contribution.getStepExecution().getExecutionContext();
                    ctx.putString("startDate", result.startDate());
                    ctx.putString("endDate", result.endDate());
                    ctx.putInt("transactionCount", result.transactionCount());
                    ctx.putInt("lineCount", result.lineCount());
                    ctx.putString("grandTotal", result.grandTotal().toPlainString());
                    if (reportFile != null) {
                        ctx.putString("reportFile", reportFile.toString());
                    }
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }

    private static Path optionalPath(String value) {
        return (value == null || value.isBlank()) ? null : Path.of(value);
    }
}
