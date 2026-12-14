package com.carddemo.online.transactions.event;

import com.carddemo.online.transactions.dto.TransactionReportSubmission;

import java.util.Objects;

/**
 * Spring application event published by {@code CORPT00C} whenever a transaction report
 * request is confirmed. Listeners in batch modules can subscribe without introducing a
 * compile-time dependency from {@code carddemo-online-transactions} to any batch module.
 */
public record TransactionReportRequestedEvent(TransactionReportSubmission submission) {

    public TransactionReportRequestedEvent {
        Objects.requireNonNull(submission, "submission must not be null");
    }
}
