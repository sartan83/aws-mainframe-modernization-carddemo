package com.carddemo.batch.posting.model;

import java.nio.file.Path;

/**
 * Summary result of a {@code COMBTRAN} combine-transactions run.
 */
public record CombTranResult(
        int backupInputCount,
        int dailyInputCount,
        int combinedCount,
        int loadedToDatabaseCount,
        Path combinedFile) {
}
