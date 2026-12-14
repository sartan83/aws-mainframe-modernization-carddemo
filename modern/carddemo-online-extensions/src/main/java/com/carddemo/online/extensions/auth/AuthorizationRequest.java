package com.carddemo.online.extensions.auth;

import java.math.BigDecimal;

/**
 * Pending authorization request mirroring copybook {@code CCPAURQY.cpy}
 * and {@code COPAUA0C.cbl} comma-delimited MQ request parsing ({@code 2100-EXTRACT-REQUEST-MSG}).
 */
public record AuthorizationRequest(
        String authDate,
        String authTime,
        String cardNum,
        String authType,
        String cardExpiryDate,
        String messageType,
        String messageSource,
        String processingCode,
        BigDecimal transactionAmt,
        String merchantCatgCode,
        String acqrCountryCode,
        String posEntryMode,
        String merchantId,
        String merchantName,
        String merchantCity,
        String merchantState,
        String merchantZip,
        String transactionId) {

    public static AuthorizationRequest fromCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            throw new IllegalArgumentException("Authorization request CSV must not be blank");
        }
        String[] parts = csv.split(",", -1);
        BigDecimal amt = parseAmount(part(parts, 8));
        return new AuthorizationRequest(
                part(parts, 0),
                part(parts, 1),
                part(parts, 2),
                part(parts, 3),
                part(parts, 4),
                part(parts, 5),
                part(parts, 6),
                part(parts, 7),
                amt,
                part(parts, 9),
                part(parts, 10),
                part(parts, 11),
                part(parts, 12),
                part(parts, 13),
                part(parts, 14),
                part(parts, 15),
                part(parts, 16),
                part(parts, 17));
    }

    public String toCsv() {
        return String.join(",",
                safe(authDate),
                safe(authTime),
                safe(cardNum),
                safe(authType),
                safe(cardExpiryDate),
                safe(messageType),
                safe(messageSource),
                safe(processingCode),
                transactionAmt == null ? "0.00" : transactionAmt.toPlainString(),
                safe(merchantCatgCode),
                safe(acqrCountryCode),
                safe(posEntryMode),
                safe(merchantId),
                safe(merchantName),
                safe(merchantCity),
                safe(merchantState),
                safe(merchantZip),
                safe(transactionId));
    }

    private static String part(String[] parts, int index) {
        return index < parts.length ? parts[index].trim() : "";
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static BigDecimal parseAmount(String s) {
        if (s == null || s.isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(s.trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }
}
