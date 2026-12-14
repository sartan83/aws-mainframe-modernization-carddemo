package com.carddemo.batch.orchestrator.model;

import java.util.List;
import java.util.Map;

/**
 * Summary of the configured DAG order, optional batch jobs, and beans currently registered in Spring.
 */
public record JobCatalogResponse(
        List<String> fullCycleDag,
        List<String> optionalJobs,
        Map<String, Boolean> registeredBeans
) {
}
