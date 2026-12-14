package com.carddemo.common;

/**
 * Standard CardDemo messages and abend data structure ported from
 * {@code CSMSG01Y.cpy} and {@code CSMSG02Y.cpy}.
 */
public final class CardDemoMessages {

    private CardDemoMessages() {
    }

    // CSMSG01Y.cpy — CCDA-COMMON-MESSAGES (exact 50-char fixed values + trimmed forms)
    public static final String MSG_THANK_YOU_FIXED =
            "Thank you for using CardDemo application...      ";
    public static final String MSG_INVALID_KEY_FIXED =
            "Invalid key pressed. Please see below...         ";

    public static final String MSG_THANK_YOU = MSG_THANK_YOU_FIXED.trim();
    public static final String MSG_INVALID_KEY = MSG_INVALID_KEY_FIXED.trim();

    /**
     * Port of {@code CSMSG02Y.cpy} ({@code ABEND-DATA}).
     */
    public record AbendData(
            String abendCode,
            String abendCulprit,
            String abendReason,
            String abendMsg) {

        public static AbendData of(String abendCode, String abendCulprit, String abendReason, String abendMsg) {
            return new AbendData(
                    abendCode == null ? "" : abendCode,
                    abendCulprit == null ? "" : abendCulprit,
                    abendReason == null ? "" : abendReason,
                    abendMsg == null ? "" : abendMsg
            );
        }

        public String formattedSummary() {
            return String.format("ABEND %s in %s: %s (%s)", abendCode, abendCulprit, abendMsg, abendReason);
        }
    }
}
