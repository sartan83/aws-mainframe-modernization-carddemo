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

/**
 * Spring Batch configuration for {@code cbpaup0cJob} ({@code CBPAUP0C.cbl} / {@code CBPAUP0J.jcl}).
 */
@Configuration
public class Cbpaup0cPurgeJobConfig {

    @Bean(name = "cbpaup0cJob")
    public Job cbpaup0cJob(JobRepository jobRepository, Step cbpaup0cPurgeStep) {
        return new JobBuilder("cbpaup0cJob", jobRepository)
                .start(cbpaup0cPurgeStep)
                .build();
    }

    @Bean
    public Step cbpaup0cPurgeStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            Cbpaup0cPurgeService purgeService) {
        return new StepBuilder("cbpaup0cPurgeStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    String expiryDaysStr = params.getString("expiryDays");
                    Integer expiryDays = (expiryDaysStr != null && !expiryDaysStr.isBlank())
                            ? Integer.valueOf(expiryDaysStr.trim())
                            : null;
                    String currentDate = params.getString("currentDate");
                    String parmInfo = params.getString("parmInfo");

                    Cbpaup0cPurgeService.PurgeSummary summary =
                            purgeService.purgeExpiredAuthorizations(expiryDays, currentDate, parmInfo);

                    ExecutionContext ctx = chunkContext.getStepContext().getStepExecution().getExecutionContext();
                    ctx.putInt("currentYyddd", summary.currentYyddd());
                    ctx.putInt("expiryDays", summary.expiryDays());
                    ctx.putInt("summariesRead", summary.summariesRead());
                    ctx.putInt("summariesDeleted", summary.summariesDeleted());
                    ctx.putInt("detailsRead", summary.detailsRead());
                    ctx.putInt("detailsDeleted", summary.detailsDeleted());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }
}
