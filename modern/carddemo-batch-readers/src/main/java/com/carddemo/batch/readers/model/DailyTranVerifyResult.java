package com.carddemo.batch.readers.model;

import java.util.List;

public record DailyTranVerifyResult(
        int recordsRead,
        int verifiedCount,
        int missingXrefCount,
        int missingAccountCount,
        int skippedLowValuesCount,
        List<String> displayLines,
        List<String> notices
) {
}
