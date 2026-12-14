package com.carddemo.batch.statements;

import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.file.Path;

/**
 * Spring Batch job definitions for {@code INTCALC.jcl} ({@code intcalcJob})
 * and {@code CREASTMT.JCL} + {@code TXT2PDF1.JCL} ({@code creastmtJob}).
 */
@Configuration
@AutoConfigurationPackage(basePackages = "com.carddemo.data")
public class BatchStatementsJobConfig {

    public static final String PARAM_DATE = "parmDate";
    public static final String PARAM_TRANSACT_OUTPUT_PATH = "transactOutputPath";
    public static final String PARAM_TEXT_OUTPUT_PATH = "textOutputPath";
    public static final String PARAM_HTML_OUTPUT_PATH = "htmlOutputPath";
    public static final String PARAM_PDF_OUTPUT_PATH = "pdfOutputPath";
    public static final String PARAM_GENERATE_PDF = "generatePdf";

    @Bean(name = "intcalcJob")
    public Job intcalcJob(JobRepository jobRepository, Step intcalcStep) {
        return new JobBuilder("intcalcJob", jobRepository)
                .start(intcalcStep)
                .build();
    }

    @Bean
    public Step intcalcStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            InterestCalculationService interestCalculationService
    ) {
        return new StepBuilder("intcalcStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    String parmDate = params.getString(PARAM_DATE);
                    String transactOut = params.getString(PARAM_TRANSACT_OUTPUT_PATH);
                    Path outputPath = isBlank(transactOut) ? null : Path.of(transactOut);

                    InterestCalculationResult result =
                            interestCalculationService.calculateMonthlyInterest(parmDate, outputPath);

                    ExecutionContext ctx = chunkContext.getStepContext().getStepExecution().getExecutionContext();
                    ctx.putInt("categoryBalancesRead", result.categoryBalancesRead());
                    ctx.putInt("accountsUpdated", result.accountsUpdated());
                    ctx.putInt("transactionsPosted", result.transactionsPosted());
                    ctx.putString("totalInterestPosted", result.totalInterestPosted().toPlainString());
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }

    @Bean(name = "creastmtJob")
    public Job creastmtJob(JobRepository jobRepository, Step creastmtStep) {
        return new JobBuilder("creastmtJob", jobRepository)
                .start(creastmtStep)
                .build();
    }

    @Bean
    public Step creastmtStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            StatementGenerationService statementGenerationService
    ) {
        return new StepBuilder("creastmtStep", jobRepository)
                .tasklet((contribution, chunkContext) -> {
                    JobParameters params = chunkContext.getStepContext().getStepExecution().getJobParameters();
                    String textOut = params.getString(PARAM_TEXT_OUTPUT_PATH);
                    String htmlOut = params.getString(PARAM_HTML_OUTPUT_PATH);
                    String pdfOut = params.getString(PARAM_PDF_OUTPUT_PATH);
                    String genPdfParam = params.getString(PARAM_GENERATE_PDF);

                    Path textPath = isBlank(textOut) ? null : Path.of(textOut);
                    Path htmlPath = isBlank(htmlOut) ? null : Path.of(htmlOut);
                    Path pdfPath = isBlank(pdfOut) ? null : Path.of(pdfOut);
                    boolean generatePdf = Boolean.parseBoolean(genPdfParam) || pdfPath != null;

                    StatementGenerationResult result =
                            statementGenerationService.generateStatements(textPath, htmlPath, pdfPath, generatePdf);

                    ExecutionContext ctx = chunkContext.getStepContext().getStepExecution().getExecutionContext();
                    ctx.putInt("cardsProcessed", result.cardsProcessed());
                    ctx.putInt("transactionsPrinted", result.transactionsPrinted());
                    ctx.putInt("textLineCount", result.textLines().size());
                    ctx.putInt("htmlLineCount", result.htmlLines().size());
                    ctx.putInt("pdfByteCount", result.pdfBytes() == null ? 0 : result.pdfBytes().length);
                    return RepeatStatus.FINISHED;
                }, transactionManager)
                .build();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
