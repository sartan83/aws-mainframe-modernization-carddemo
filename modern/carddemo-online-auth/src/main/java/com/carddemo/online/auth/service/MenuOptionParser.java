package com.carddemo.online.auth.service;

import java.util.OptionalInt;

/**
 * Parses 2-character menu option inputs for {@code COMEN01C} and {@code COADM01C}.
 *
 * <p><strong>COBOL Parity Exception Note (alphanumeric-to-numeric MOVE quirks):</strong>
 * In {@code COMEN01C.cbl} (lines 117–134) and {@code COADM01C.cbl} (lines 121–138),
 * the raw 2-byte BMS {@code OPTIONI} field is stripped of trailing spaces, moved into
 * {@code WS-OPTION-X PIC X(02) JUST RIGHT}, spaces are replaced with {@code '0'}, and
 * {@code WS-OPTION-X} is moved into {@code WS-OPTION PIC 9(02)} before testing
 * {@code WS-OPTION IS NOT NUMERIC OR WS-OPTION > OPT-COUNT OR WS-OPTION = ZEROS}.
 * In Enterprise COBOL / GnuCOBOL:
 * <ul>
 *   <li>Moving non-numeric bytes into {@code PIC 9(02)} copies raw bytes without throwing,
 *       and {@code IS NOT NUMERIC} rejects them;</li>
 *   <li>An input longer than 2 characters would be silently left-truncated by {@code JUST RIGHT}
 *       (on 3270 BMS the field is capped at {@code LENGTH=2}, but REST/HTTP callers can send
 *       arbitrary strings);</li>
 *   <li>Embedded spaces in a 2-char field (e.g. {@code "1 "}) become {@code "01"} after
 *       right-justification and space-to-zero replacement.</li>
 * </ul>
 * This Java port preserves exact parity for all valid 1–2 digit inputs (including leading/trailing
 * whitespace and leading zeros like {@code "01"} or {@code " 2 "}), while strictly rejecting
 * non-digit inputs, signs ({@code "+1"}, {@code "-1"}), inputs exceeding 2 digits, zero, and
 * out-of-range numbers without silent truncation.
 */
public final class MenuOptionParser {

    private MenuOptionParser() {
    }

    /**
     * Parses a menu option string and validates it against {@code 1..maxOption}.
     *
     * @param rawOption raw option string from REST or HTML form
     * @param maxOption maximum valid option number (inclusive)
     * @return parsed option number if valid, or empty if invalid
     */
    public static OptionalInt parse(String rawOption, int maxOption) {
        if (rawOption == null) {
            return OptionalInt.empty();
        }
        String trimmed = rawOption.trim();
        if (trimmed.isEmpty() || trimmed.length() > 2) {
            return OptionalInt.empty();
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch < '0' || ch > '9') {
                return OptionalInt.empty();
            }
        }
        int parsed = Integer.parseInt(trimmed);
        if (parsed <= 0 || parsed > maxOption) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(parsed);
    }
}
