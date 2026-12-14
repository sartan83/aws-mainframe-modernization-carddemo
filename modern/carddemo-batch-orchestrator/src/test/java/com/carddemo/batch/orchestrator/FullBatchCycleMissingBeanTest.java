package com.carddemo.batch.orchestrator;

import com.carddemo.batch.orchestrator.gdg.GdgArchiveManager;
import com.carddemo.batch.orchestrator.model.FullBatchCycleResult;
import com.carddemo.common.CardDemoClock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.context.support.StaticApplicationContext;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class FullBatchCycleMissingBeanTest {

    @TempDir
    Path tempDir;

    @Test
    void marksMissingJobBeanAndSkipsDownstreamSteps() {
        StaticApplicationContext emptyContext = new StaticApplicationContext();
        emptyContext.refresh();
        JobLauncher mockLauncher = mock(JobLauncher.class);

        FullBatchCycleService service = new FullBatchCycleService(
                emptyContext,
                mockLauncher,
                new GdgArchiveManager(tempDir),
                new CardDemoClock()
        );

        FullBatchCycleResult result = service.runFullCycle();

        assertEquals(FullBatchCycleService.STATUS_FAILED, result.status());
        assertEquals(6, result.steps().size());
        assertEquals("tranbkpJob", result.steps().get(0).jobName());
        assertEquals(FullBatchCycleService.STATUS_MISSING_BEAN, result.steps().get(0).status());
        for (int i = 1; i < 6; i++) {
            assertEquals(FullBatchCycleService.STATUS_SKIPPED, result.steps().get(i).status());
            assertTrue(result.steps().get(i).errorMessage().contains("tranbkpJob"));
        }
        verifyNoInteractions(mockLauncher);
    }
}
