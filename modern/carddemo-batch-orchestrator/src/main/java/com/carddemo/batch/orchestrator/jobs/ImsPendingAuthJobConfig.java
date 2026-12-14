package com.carddemo.batch.orchestrator.jobs;

import com.carddemo.batch.orchestrator.gdg.GdgArchiveManager;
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
 * Spring Batch configuration for {@code paudblodJob} ({@code PAUDBLOD.CBL} / {@code LOADPADB.JCL})
 * and {@code paudbunlJob} ({@code PAUDBUNL.CBL} / {@code DBUNLDGS.CBL} / {@code UNLDPADB.JCL} / {@code UNLDGSAM.JCL}).
 */
@Configuration
public class ImsPendingAuthJobConfig {

    @Bean(name = "paudblodJob")
    public Job paudblodJob(JobRepository jobRepository, Step paudblodStep) {
        return new JobBuilder("paudblodJob", jobRepository)
                .start(paudblodStep)
                .build();
    }

    @Bean
    public Step paudblodStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            ImsPendingAuthTransferService transferService) {
        return new StepBuilder("paudblodStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    String unloadFile = params.getString("unloadFile");
                    String rootFile = params.getString("rootFile");
                    String childFile = params.getString("childFile");

                    ImsPendingAuthTransferService.LoadSummary summary;
                    if (unloadFile != null && !unloadFile.isBlank()) {
                        summary = transferService.loadFromHdUnloadFile(Path.of(unloadFile));
                    } else if ((rootFile != null && !rootFile.isBlank()) || (childFile != null && !childFile.isBlank())) {
                        Path rootPath = (rootFile != null && !rootFile.isBlank()) ? Path.of(rootFile) : null;
                        Path childPath = (childFile != null && !childFile.isBlank()) ? Path.of(childFile) : null;
                        summary = transferService.loadFromSequentialFiles(rootPath, childPath);
                    } else {
                        throw new IllegalArgumentException(
                                "paudblodJob requires either 'unloadFile' or 'rootFile'/'childFile' job parameter");
                    }

                    ExecutionContext ctx = chunkContext.getStepContext().getStepExecution().getExecutionContext();
                    ctx.putInt("summariesRead", summary.summariesRead());
                    ctx.putInt("summariesInserted", summary.summariesInserted());
                    ctx.putInt("summariesSkippedDuplicate", summary.summariesSkippedDuplicate());
                    ctx.putInt("detailsRead", summary.detailsRead());
                    ctx.putInt("detailsInserted", summary.detailsInserted());
                    ctx.putInt("detailsSkippedDuplicate", summary.detailsSkippedDuplicate());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }

    @Bean(name = "paudbunlJob")
    public Job paudbunlJob(JobRepository jobRepository, Step paudbunlStep) {
        return new JobBuilder("paudbunlJob", jobRepository)
                .start(paudbunlStep)
                .build();
    }

    @Bean
    public Step paudbunlStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            ImsPendingAuthTransferService transferService,
            GdgArchiveManager gdgArchiveManager) {
        return new StepBuilder("paudbunlStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    String mode = params.getString("mode");
                    boolean gsamMode = "gsam".equalsIgnoreCase(mode);
                    String rootOutParam = params.getString("rootOutputFile");
                    String childOutParam = params.getString("childOutputFile");
                    String outputDirParam = params.getString("outputDir");

                    Path baseDir;
                    if (outputDirParam != null && !outputDirParam.isBlank()) {
                        baseDir = Path.of(outputDirParam);
                    } else {
                        baseDir = gdgArchiveManager.allocateNextGeneration(gsamMode ? "DBUNLDGS" : "PAUDBUNL").path();
                    }

                    Path rootOut = (rootOutParam != null && !rootOutParam.isBlank())
                            ? Path.of(rootOutParam)
                            : baseDir.resolve(gsamMode ? "PAUTDB.ROOT.GSAM" : "PAUTDB.ROOT.FILEO");
                    Path childOut = (childOutParam != null && !childOutParam.isBlank())
                            ? Path.of(childOutParam)
                            : baseDir.resolve(gsamMode ? "PAUTDB.CHILD.GSAM" : "PAUTDB.CHILD.FILEO");

                    ImsPendingAuthTransferService.UnloadSummary summary =
                            transferService.unloadToSequentialFiles(rootOut, childOut);

                    ExecutionContext ctx = chunkContext.getStepContext().getStepExecution().getExecutionContext();
                    ctx.putString("rootOutputFile", summary.rootOutputFile().toString());
                    ctx.putString("childOutputFile", summary.childOutputFile().toString());
                    ctx.putInt("summariesWritten", summary.summariesWritten());
                    ctx.putInt("detailsWritten", summary.detailsWritten());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }
}
