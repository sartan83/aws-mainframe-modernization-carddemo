package com.carddemo.batch.posting.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Summary result of a {@code CBTRN03C} ({@code TRANREPT}) transaction detail report run.
 */
public record TranReptResult(
        String startDate,
        String endDate,
        int transactionCount,
        int lineCount,
        BigDecimal grandTotal,
        List<String> reportLines) {

    public TranReptResult {
        reportLines = List.copyOf(reportLines);
    }
}
