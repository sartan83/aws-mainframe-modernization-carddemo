package com.carddemo.batch.orchestrator.jobs;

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
 * Spring Batch configuration for {@code cobtupdtJob} ({@code COBTUPDT.cbl} / {@code MNTTRDB2.jcl}).
 */
@Configuration
public class CobtupdtJobConfig {

    @Bean(name = "cobtupdtJob")
    public Job cobtupdtJob(JobRepository jobRepository, Step cobtupdtStep) {
        return new JobBuilder("cobtupdtJob", jobRepository)
                .start(cobtupdtStep)
                .build();
    }

    @Bean
    public Step cobtupdtStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            CobtupdtBatchService cobtupdtBatchService) {
        return new StepBuilder("cobtupdtStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    String inputFile = params.getString("inputFile");
                    if (inputFile == null || inputFile.isBlank()) {
                        throw new IllegalArgumentException("cobtupdtJob requires 'inputFile' job parameter");
                    }
                    String encoding = params.getString("encoding");
                    boolean ebcdicFixed = "CP037".equalsIgnoreCase(encoding) || "EBCDIC".equalsIgnoreCase(encoding);
                    boolean cascadeCategories = "true".equalsIgnoreCase(params.getString("cascadeCategories"));

                    CobtupdtBatchService.UpdateSummary summary =
                            cobtupdtBatchService.processFile(Path.of(inputFile), ebcdicFixed, cascadeCategories);

                    ExecutionContext ctx = chunkContext.getStepContext().getStepExecution().getExecutionContext();
                    ctx.putInt("recordsProcessed", summary.recordsProcessed());
                    ctx.putInt("inserted", summary.inserted());
                    ctx.putInt("updated", summary.updated());
                    ctx.putInt("deleted", summary.deleted());
                    ctx.putInt("categoriesDeleted", summary.categoriesDeleted());
                    ctx.putInt("commentsIgnored", summary.commentsIgnored());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }
}
