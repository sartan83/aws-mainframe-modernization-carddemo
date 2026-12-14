package com.carddemo.online.extensions.auth;

import java.util.Map;

/**
 * Decline reason lookup table mirroring {@code COPAUS1C.cbl} {@code WS-DECLINE-REASON-TABLE}.
 */
public final class AuthorizationDeclineReason {

    public static final String RESP_APPROVED = "00";
    public static final String RESP_DECLINED = "05";

    public static final String REASON_APPROVED = "0000";
    public static final String REASON_INVALID_CARD = "3100";
    public static final String REASON_INSUFFICIENT_FUNDS = "4100";
    public static final String REASON_CARD_NOT_ACTIVE = "4200";
    public static final String REASON_ACCOUNT_CLOSED = "4300";
    public static final String REASON_EXCEED_DAILY_LIMIT = "4400";
    public static final String REASON_CARD_FRAUD = "5100";
    public static final String REASON_MERCHANT_FRAUD = "5200";
    public static final String REASON_LOST_CARD = "5300";
    public static final String REASON_UNKNOWN = "9000";

    private static final Map<String, String> DESCRIPTIONS = Map.of(
            REASON_APPROVED, "0000-APPROVED",
            REASON_INVALID_CARD, "3100-INVALID CARD",
            REASON_INSUFFICIENT_FUNDS, "4100-INSUFFICNT FUND",
            REASON_CARD_NOT_ACTIVE, "4200-CARD NOT ACTIVE",
            REASON_ACCOUNT_CLOSED, "4300-ACCOUNT CLOSED",
            REASON_EXCEED_DAILY_LIMIT, "4400-EXCED DAILY LMT",
            REASON_CARD_FRAUD, "5100-CARD FRAUD",
            REASON_MERCHANT_FRAUD, "5200-MERCHANT FRAUD",
            REASON_LOST_CARD, "5300-LOST CARD",
            REASON_UNKNOWN, "9000-UNKNOWN"
    );

    private AuthorizationDeclineReason() {
    }

    public static String describe(String reasonCode) {
        if (reasonCode == null || reasonCode.isBlank()) {
            return "9999-ERROR";
        }
        return DESCRIPTIONS.getOrDefault(reasonCode.trim(), "9999-ERROR");
    }
}
