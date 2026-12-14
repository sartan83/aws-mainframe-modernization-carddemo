package com.carddemo.batch.posting.model;

import java.nio.file.Path;

/**
 * Summary result of a {@code TRANBKP} transaction backup run.
 */
public record TranBkpResult(
        int backedUpCount,
        int deletedCount,
        Path backupFile) {
}
