package com.carddemo.batch.orchestrator.gdg;

import java.nio.file.Path;
import java.time.Instant;

/**
 * Represents a single z/OS GDG-style versioned generation directory (e.g. {@code G0001V00}).
 */
public record GdgGeneration(
        String datasetGroup,
        int generationNumber,
        String generationId,
        Path path,
        Instant createdAt
) {
}
