package com.carddemo.online.transactions.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * COBOL-faithful formatting and parsing utilities shared across
 * {@code COTRN00C}, {@code COTRN01C}, {@code COTRN02C}, and {@code CORPT00C}.
 */
public final class TransactionFormatting {

    public static final int LIST_DESC_MAX_LEN = 26;

    private TransactionFormatting() {
    }

    /**
     * Formats an amount according to COBOL {@code PIC +99999999.99}
     * (12 characters: explicit {@code +} or {@code -} sign, 8 zero-padded integer digits,
     * decimal point, and 2 fractional digits).
     */
    public static String formatCobolAmount(BigDecimal amount) {
        BigDecimal value = (amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.HALF_UP);
        char sign = value.signum() < 0 ? '-' : '+';
        BigDecimal abs = value.abs();
        String formatted = String.format(Locale.ROOT, "%011.2f", abs);
        return sign + formatted;
    }

    /**
     * Extracts {@code MM/DD/YY} from {@code TRAN-ORIG-TS} ({@code YYYY-MM-DD...}),
     * matching {@code COTRN00C.cbl} lines 384-388.
     */
    public static String formatOrigDateMmDdYy(String tranOrigTs) {
        if (tranOrigTs == null || tranOrigTs.length() < 10) {
            return "00/00/00";
        }
        String yy = tranOrigTs.substring(2, 4);
        String mm = tranOrigTs.substring(5, 7);
        String dd = tranOrigTs.substring(8, 10);
        return mm + "/" + dd + "/" + yy;
    }

    /**
     * Extracts the leading {@code YYYY-MM-DD} date portion of a timestamp string.
     */
    public static String extractYyyyMmDd(String timestamp) {
        if (timestamp == null) {
            return "";
        }
        String trimmed = timestamp.trim();
        return trimmed.length() >= 10 ? trimmed.substring(0, 10) : trimmed;
    }

    public static String truncateDescription(String description) {
        if (description == null) {
            return "";
        }
        return description.length() <= LIST_DESC_MAX_LEN
                ? description
                : description.substring(0, LIST_DESC_MAX_LEN);
    }

    public static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    public static boolean isAllDigits(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    public static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
