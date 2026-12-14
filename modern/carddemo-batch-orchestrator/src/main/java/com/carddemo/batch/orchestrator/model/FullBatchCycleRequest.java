package com.carddemo.batch.orchestrator.model;

import java.util.Map;

/**
 * Optional request payload for triggering the full CardDemo batch cycle.
 */
public record FullBatchCycleRequest(
        String businessDate,
        Map<String, String> parameters
) {
    public static FullBatchCycleRequest empty() {
        return new FullBatchCycleRequest(null, Map.of());
    }
}
