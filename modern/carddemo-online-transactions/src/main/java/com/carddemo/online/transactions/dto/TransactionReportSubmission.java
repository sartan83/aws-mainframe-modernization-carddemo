package com.carddemo.online.transactions.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Immutable submission receipt produced by {@code CORPT00C} when a transaction report
 * request is confirmed and dispatched (replacing CICS TDQ {@code JOBS} / {@code INTRDR}).
 */
public record TransactionReportSubmission(
        String jobReferenceId,
        TransactionReportType reportType,
        String reportName,
        LocalDate startDate,
        LocalDate endDate,
        LocalDateTime submittedAt,
        String requestedBy) {
}
