package com.carddemo.batch.orchestrator.model;

import java.util.List;
import java.util.Map;

/**
 * Per-job execution result returned by {@link com.carddemo.batch.orchestrator.FullBatchCycleService}.
 */
public record BatchStepResult(
        String jobName,
        Long executionId,
        String status,
        String exitCode,
        long durationMs,
        String gdgGeneration,
        String outputDir,
        List<String> outputArtifacts,
        Map<String, Object> metrics,
        String errorMessage
) {
}
