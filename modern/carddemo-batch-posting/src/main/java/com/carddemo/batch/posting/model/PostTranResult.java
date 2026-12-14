package com.carddemo.batch.posting.model;

import java.util.List;

/**
 * Summary result of a {@code CBTRN02C} ({@code POSTTRAN}) daily transaction posting run.
 */
public record PostTranResult(
        int processedCount,
        int postedCount,
        int rejectedCount,
        int returnCode,
        List<RejectedTransaction> rejectedTransactions) {

    public PostTranResult {
        rejectedTransactions = List.copyOf(rejectedTransactions);
    }
}
