package com.carddemo.online.extensions.auth;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Pending authorization reply mirroring copybook {@code CCPAURLY.cpy}
 * and {@code COPAUA0C.cbl} comma-delimited MQ reply formatting.
 */
public record AuthorizationResponse(
        String cardNum,
        String transactionId,
        String authIdCode,
        String authRespCode,
        String authRespReason,
        BigDecimal approvedAmt) {

    public boolean isApproved() {
        return AuthorizationDeclineReason.RESP_APPROVED.equals(authRespCode);
    }

    public String toCsv() {
        BigDecimal amt = approvedAmt == null
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : approvedAmt.setScale(2, RoundingMode.HALF_UP);
        return String.join(",",
                safe(cardNum),
                safe(transactionId),
                safe(authIdCode),
                safe(authRespCode),
                safe(authRespReason),
                amt.toPlainString());
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
