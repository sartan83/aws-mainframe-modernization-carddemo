package com.carddemo.batch.orchestrator.model;

import java.util.List;

/**
 * Aggregate execution result for the {@code fullBatchCycle} DAG.
 */
public record FullBatchCycleResult(
        String runId,
        String businessDate,
        String status,
        long totalDurationMs,
        String gdgGeneration,
        String cycleOutputDir,
        List<BatchStepResult> steps,
        List<String> outputArtifacts
) {
}
