package com.carddemo.batch.readers.model;

public record ReproResult(
        int recordsCopied,
        int skippedLowValuesCount,
        String sourceDescription,
        String targetDescription
) {
}
