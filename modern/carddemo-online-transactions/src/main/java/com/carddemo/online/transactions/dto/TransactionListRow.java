package com.carddemo.online.transactions.dto;

import java.math.BigDecimal;

/**
 * Single row displayed on the {@code COTRN00C} ({@code COTRN0A}) 10-row transaction list screen.
 */
public record TransactionListRow(
        String tranId,
        String origDate,
        String description,
        String displayDescription,
        BigDecimal amount,
        String formattedAmount) {
}
