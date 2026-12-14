package com.carddemo.online.billpay.dto;

import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenFieldError;

import java.math.BigDecimal;
import java.util.List;

/**
 * Domain result of a Bill Payment screen operation ({@code COBIL00C}).
 */
public record BillPaymentResult(
        Outcome outcome,
        String acctId,
        BigDecimal currentBalance,
        String formattedBalance,
        String confirm,
        String transactionId,
        BigDecimal paidAmount,
        String message,
        MessageSeverity severity,
        boolean cleared,
        boolean paymentCompleted,
        boolean requiresConfirmation,
        String focusField,
        List<ScreenFieldError> fieldErrors
) {

    public enum Outcome {
        CLEARED,
        CONFIRMATION_REQUIRED,
        PAYMENT_SUCCESS,
        VALIDATION_ERROR,
        NOTHING_TO_PAY,
        NOT_FOUND,
        DUPLICATE_TRANSACTION
    }

    public boolean hasErrors() {
        return severity == MessageSeverity.ERROR || (fieldErrors != null && !fieldErrors.isEmpty());
    }
}
