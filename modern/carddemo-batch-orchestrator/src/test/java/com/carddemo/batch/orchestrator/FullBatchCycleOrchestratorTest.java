package com.carddemo.batch.orchestrator;

import com.carddemo.batch.orchestrator.model.BatchStepResult;
import com.carddemo.batch.orchestrator.model.FullBatchCycleRequest;
import com.carddemo.batch.orchestrator.model.FullBatchCycleResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Import(FullBatchCycleOrchestratorTest.MockDagJobsConfig.class)
class FullBatchCycleOrchestratorTest extends AbstractBatchOrchestratorIntegrationTest {

    static final List<String> EXECUTED_ORDER = Collections.synchronizedList(new ArrayList<>());
    static final AtomicReference<String> FAIL_JOB = new AtomicReference<>(null);

    @TestConfiguration
    static class MockDagJobsConfig {

        private Job stubJob(String jobName, JobRepository jobRepository, PlatformTransactionManager txManager) {
            Step step = new StepBuilder(jobName + "Step", jobRepository)
                    .tasklet((contribution, chunkContext) -> {
                        EXECUTED_ORDER.add(jobName);
                        if (jobName.equals(FAIL_JOB.get())) {
                            throw new IllegalStateException("Simulated failure in " + jobName);
                        }
                        String outputDir = chunkContext.getStepContext().getStepExecution()
                                .getJobParameters().getString("outputDir");
                        if (outputDir != null && !outputDir.isBlank()) {
                            Path artifact = Path.of(outputDir).resolve(jobName + ".out");
                            Files.writeString(artifact, "ok:" + jobName);
                            chunkContext.getStepContext().getStepExecution()
                                    .getExecutionContext().putString("outputFile", artifact.toString());
                        }
                        return RepeatStatus.FINISHED;
                    }, txManager)
                    .build();
            return new JobBuilder(jobName, jobRepository).start(step).build();
        }

        @Bean(name = "tranbkpJob")
        Job tranbkpJob(JobRepository r, PlatformTransactionManager tx) {
            return stubJob("tranbkpJob", r, tx);
        }

        @Bean(name = "combtranJob")
        Job combtranJob(JobRepository r, PlatformTransactionManager tx) {
            return stubJob("combtranJob", r, tx);
        }

        @Bean(name = "posttranJob")
        Job posttranJob(JobRepository r, PlatformTransactionManager tx) {
            return stubJob("posttranJob", r, tx);
        }

        @Bean(name = "intcalcJob")
        Job intcalcJob(JobRepository r, PlatformTransactionManager tx) {
            return stubJob("intcalcJob", r, tx);
        }

        @Bean(name = "creastmtJob")
        Job creastmtJob(JobRepository r, PlatformTransactionManager tx) {
            return stubJob("creastmtJob", r, tx);
        }

        @Bean(name = "tranreptJob")
        Job tranreptJob(JobRepository r, PlatformTransactionManager tx) {
            return stubJob("tranreptJob", r, tx);
        }
    }

    @Autowired
    FullBatchCycleService fullBatchCycleService;

    @Autowired
    MockMvc mockMvc;

    @BeforeEach
    void resetState() {
        EXECUTED_ORDER.clear();
        FAIL_JOB.set(null);
    }

    @Test
    void executesFullCycleInExactDagOrderAndArchivesArtifacts() {
        FullBatchCycleResult result = fullBatchCycleService.runFullCycle(
                new FullBatchCycleRequest("2026-12-14", Map.of("triggeredBy", "junit")));

        assertEquals(FullBatchCycleService.STATUS_COMPLETED, result.status());
        assertEquals("2026-12-14", result.businessDate());
        assertNotNull(result.gdgGeneration());
        assertEquals(FullBatchCycleService.FULL_CYCLE_JOB_ORDER, EXECUTED_ORDER);
        assertEquals(6, result.steps().size());
        assertEquals(6, result.outputArtifacts().size());

        for (int i = 0; i < FullBatchCycleService.FULL_CYCLE_JOB_ORDER.size(); i++) {
            BatchStepResult step = result.steps().get(i);
            String expectedName = FullBatchCycleService.FULL_CYCLE_JOB_ORDER.get(i);
            assertEquals(expectedName, step.jobName());
            assertEquals(FullBatchCycleService.STATUS_COMPLETED, step.status());
            assertNotNull(step.executionId());
            assertNotNull(step.gdgGeneration());
            assertEquals(1, step.outputArtifacts().size());
            assertTrue(step.outputArtifacts().get(0).endsWith(expectedName + ".out"));
        }
    }

    @Test
    void shortCircuitsDownstreamStepsWhenUpstreamJobFails() {
        FAIL_JOB.set("posttranJob");

        FullBatchCycleResult result = fullBatchCycleService.runFullCycle();

        assertEquals(FullBatchCycleService.STATUS_FAILED, result.status());
        assertEquals(List.of("tranbkpJob", "combtranJob", "posttranJob"), EXECUTED_ORDER);
        assertEquals(6, result.steps().size());

        assertEquals(FullBatchCycleService.STATUS_COMPLETED, result.steps().get(0).status());
        assertEquals(FullBatchCycleService.STATUS_COMPLETED, result.steps().get(1).status());
        assertEquals(FullBatchCycleService.STATUS_FAILED, result.steps().get(2).status());
        assertTrue(result.steps().get(2).errorMessage().contains("Simulated failure in posttranJob"));

        for (int i = 3; i < 6; i++) {
            assertEquals(FullBatchCycleService.STATUS_SKIPPED, result.steps().get(i).status());
            assertTrue(result.steps().get(i).errorMessage().contains("posttranJob"));
        }
    }

    @Test
    void restEndpointsTriggerFullCycleSingleJobCatalogAndGdgListing() throws Exception {
        mockMvc.perform(post("/api/batch/full-cycle")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessDate\":\"2026-12-14\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.steps.length()").value(6))
                .andExpect(jsonPath("$.steps[0].jobName").value("tranbkpJob"))
                .andExpect(jsonPath("$.steps[5].jobName").value("tranreptJob"));

        mockMvc.perform(post("/api/batch/jobs/tranbkpJob")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobName").value("tranbkpJob"))
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(post("/api/batch/jobs/nonExistentJob"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value("MISSING_BEAN"));

        mockMvc.perform(get("/api/batch/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullCycleDag.length()").value(6))
                .andExpect(jsonPath("$.optionalJobs.length()").value(4))
                .andExpect(jsonPath("$.registeredBeans.cbpaup0cJob").value(true))
                .andExpect(jsonPath("$.registeredBeans.paudblodJob").value(true))
                .andExpect(jsonPath("$.registeredBeans.paudbunlJob").value(true))
                .andExpect(jsonPath("$.registeredBeans.cobtupdtJob").value(true));

        mockMvc.perform(get("/api/batch/gdg/FULLBATCH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].generationId").value("G0001V00"));

        FAIL_JOB.set("combtranJob");
        mockMvc.perform(post("/api/batch/full-cycle"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.steps[1].status").value("FAILED"))
                .andExpect(jsonPath("$.steps[2].status").value("SKIPPED"));

        assertFalse(fullBatchCycleService.isJobBeanRegistered("nonExistentJob"));
    }
}
