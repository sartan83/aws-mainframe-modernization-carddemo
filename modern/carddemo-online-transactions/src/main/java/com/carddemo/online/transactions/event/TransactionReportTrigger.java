package com.carddemo.online.transactions.event;

import com.carddemo.online.transactions.dto.TransactionReportSubmission;

/**
 * Decoupled SPI replacing {@code CORPT00C}'s CICS extra-partition TDQ ({@code JOBS} / {@code INTRDR})
 * JCL submission. Batch modules (e.g. {@code carddemo-batch-statements} or
 * {@code carddemo-batch-orchestrator}) may provide a Spring bean implementing this interface
 * to launch the Spring Batch transaction report job asynchronously.
 */
@FunctionalInterface
public interface TransactionReportTrigger {

    /**
     * Triggers asynchronous generation of the requested transaction report.
     *
     * @param submission validated report submission parameters
     * @return updated submission receipt (e.g. with Spring Batch execution ID), or the input submission
     */
    TransactionReportSubmission triggerReport(TransactionReportSubmission submission);
}
