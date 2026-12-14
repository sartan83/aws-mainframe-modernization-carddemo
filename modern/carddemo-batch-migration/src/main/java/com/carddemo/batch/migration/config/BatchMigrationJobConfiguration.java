package com.carddemo.batch.migration.config;

import com.carddemo.batch.migration.CbexportService;
import com.carddemo.batch.migration.CbimportService;
import com.carddemo.batch.migration.ExportResult;
import com.carddemo.batch.migration.ImportResult;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.DefaultJobParametersValidator;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.launch.support.RunIdIncrementer;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.file.Path;

/**
 * Spring Batch wiring for CBEXPORT.jcl and CBIMPORT.jcl. Job parameters replace the DD statements:
 * {@code exportFile} (EXPFILE), {@code importFile} (EXPFILE), {@code errorFile} (ERROUT) and the
 * optional {@code outputDir} (CUSTOUT/ACCTOUT/XREFOUT/TRNXOUT/CARDOUT).
 */
@Configuration
public class BatchMigrationJobConfiguration {

    public static final String EXPORT_JOB_NAME = "cbexportJob";
    public static final String IMPORT_JOB_NAME = "cbimportJob";
    public static final String PARAM_EXPORT_FILE = "exportFile";
    public static final String PARAM_IMPORT_FILE = "importFile";
    public static final String PARAM_ERROR_FILE = "errorFile";
    public static final String PARAM_OUTPUT_DIR = "outputDir";

    @Bean
    public Job cbexportJob(JobRepository jobRepository, Step cbexportStep) {
        return new JobBuilder(EXPORT_JOB_NAME, jobRepository)
                .incrementer(new RunIdIncrementer())
                .validator(new DefaultJobParametersValidator(new String[]{PARAM_EXPORT_FILE}, new String[0]))
                .start(cbexportStep)
                .build();
    }

    @Bean
    public Step cbexportStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                             Tasklet cbexportTasklet) {
        return new StepBuilder("cbexportStep", jobRepository)
                .tasklet(cbexportTasklet, transactionManager)
                .build();
    }

    @Bean
    @StepScope
    public Tasklet cbexportTasklet(CbexportService service,
                                   @Value("#{jobParameters['" + PARAM_EXPORT_FILE + "']}") String exportFile) {
        return (contribution, chunkContext) -> {
            ExportResult result = service.export(Path.of(exportFile));
            contribution.incrementWriteCount(result.totalExported());
            ExecutionContext ctx = chunkContext.getStepContext().getStepExecution().getJobExecution()
                    .getExecutionContext();
            ctx.putString("exportTimestamp", result.exportTimestamp());
            ctx.putLong("customersExported", result.customersExported());
            ctx.putLong("accountsExported", result.accountsExported());
            ctx.putLong("xrefsExported", result.xrefsExported());
            ctx.putLong("transactionsExported", result.transactionsExported());
            ctx.putLong("cardsExported", result.cardsExported());
            ctx.putLong("totalExported", result.totalExported());
            return RepeatStatus.FINISHED;
        };
    }

    @Bean
    public Job cbimportJob(JobRepository jobRepository, Step cbimportStep) {
        return new JobBuilder(IMPORT_JOB_NAME, jobRepository)
                .incrementer(new RunIdIncrementer())
                .validator(new DefaultJobParametersValidator(
                        new String[]{PARAM_IMPORT_FILE, PARAM_ERROR_FILE}, new String[0]))
                .start(cbimportStep)
                .build();
    }

    @Bean
    public Step cbimportStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
                             Tasklet cbimportTasklet) {
        return new StepBuilder("cbimportStep", jobRepository)
                .tasklet(cbimportTasklet, transactionManager)
                .build();
    }

    @Bean
    @StepScope
    public Tasklet cbimportTasklet(CbimportService service,
                                   @Value("#{jobParameters['" + PARAM_IMPORT_FILE + "']}") String importFile,
                                   @Value("#{jobParameters['" + PARAM_ERROR_FILE + "']}") String errorFile,
                                   @Value("#{jobParameters['" + PARAM_OUTPUT_DIR + "']}") String outputDir) {
        return (contribution, chunkContext) -> {
            ImportResult result = service.importFile(Path.of(importFile), Path.of(errorFile),
                    outputDir == null || outputDir.isBlank() ? null : Path.of(outputDir));
            contribution.incrementReadCount();
            contribution.incrementWriteCount(result.totalImported());
            ExecutionContext ctx = chunkContext.getStepContext().getStepExecution().getJobExecution()
                    .getExecutionContext();
            ctx.putLong("totalRecordsRead", result.totalRecordsRead());
            ctx.putLong("customersImported", result.customersImported());
            ctx.putLong("accountsImported", result.accountsImported());
            ctx.putLong("xrefsImported", result.xrefsImported());
            ctx.putLong("transactionsImported", result.transactionsImported());
            ctx.putLong("cardsImported", result.cardsImported());
            ctx.putLong("errorsWritten", result.errorsWritten());
            ctx.putLong("unknownRecordTypes", result.unknownRecordTypes());
            ctx.putLong("lowValueFieldsNormalized", result.lowValueFieldsNormalized());
            return RepeatStatus.FINISHED;
        };
    }
}
