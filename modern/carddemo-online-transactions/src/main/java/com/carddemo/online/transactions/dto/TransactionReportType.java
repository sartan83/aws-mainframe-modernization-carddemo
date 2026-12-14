package com.carddemo.online.transactions.dto;

/**
 * Report types supported by {@code CORPT00C} (Transaction Reports).
 */
public enum TransactionReportType {
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
    CUSTOM("Custom");

    private final String displayName;

    TransactionReportType(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
