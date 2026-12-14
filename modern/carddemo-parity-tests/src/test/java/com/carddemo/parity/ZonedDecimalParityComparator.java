package com.carddemo.parity;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Fixed-width and numeric-by-value parity comparator mirroring {@code tools/golden/compare.py}.
 *
 * <p>Normalizes z/OS EBCDIC zoned-decimal trailing overpunch characters
 * ({@code '{'}, {@code 'A'..'I'} positive; {@code '}'}, {@code 'J'..'R'} negative)
 * against GnuCOBOL/Java plain signed ASCII digits so monetary and numeric fields are
 * compared accurately by {@link BigDecimal} value.</p>
 */
public final class ZonedDecimalParityComparator {

    private static final Map<Character, Character> POSITIVE_OVERPUNCH = Map.of(
            '{', '0', 'A', '1', 'B', '2', 'C', '3', 'D', '4',
            'E', '5', 'F', '6', 'G', '7', 'H', '8', 'I', '9'
    );

    private static final Map<Character, Character> NEGATIVE_OVERPUNCH = Map.of(
            '}', '0', 'J', '1', 'K', '2', 'L', '3', 'M', '4',
            'N', '5', 'O', '6', 'P', '7', 'Q', '8', 'R', '9'
    );

    private ZonedDecimalParityComparator() {
    }

    public enum FieldKind {
        TEXT,
        NUMERIC,
        IGNORE
    }

    public record FieldSpec(String name, int start, int length, FieldKind kind, int scale, boolean trim) {
        public static FieldSpec text(String name, int start, int length) {
            return new FieldSpec(name, start, length, FieldKind.TEXT, 0, false);
        }

        public static FieldSpec numeric(String name, int start, int length, int scale) {
            return new FieldSpec(name, start, length, FieldKind.NUMERIC, scale, false);
        }

        public static FieldSpec ignore(String name, int start, int length) {
            return new FieldSpec(name, start, length, FieldKind.IGNORE, 0, false);
        }
    }

    public record FieldDiff(int lineNumber, String fieldName, String expected, String actual, String reason) {
    }

    /**
     * Parses a zoned-decimal (with optional z/OS overpunch) or plain signed numeric string into {@link BigDecimal}.
     */
    public static BigDecimal parseZonedDecimal(String raw, int scale) {
        Objects.requireNonNull(raw, "raw must not be null");
        String text = raw.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("Empty numeric field");
        }

        int sign = 1;
        if (text.charAt(0) == '+' || text.charAt(0) == '-') {
            sign = text.charAt(0) == '-' ? -1 : 1;
            text = text.substring(1);
        } else if (text.charAt(text.length() - 1) == '+' || text.charAt(text.length() - 1) == '-') {
            sign = text.charAt(text.length() - 1) == '-' ? -1 : 1;
            text = text.substring(0, text.length() - 1);
        }

        if (text.isEmpty()) {
            throw new IllegalArgumentException("Sign-only numeric field: " + raw);
        }

        if (text.indexOf('.') >= 0) {
            BigDecimal val = new BigDecimal(text);
            return sign < 0 ? val.negate() : val;
        }

        char last = text.charAt(text.length() - 1);
        String digits;
        if (POSITIVE_OVERPUNCH.containsKey(last)) {
            digits = text.substring(0, text.length() - 1) + POSITIVE_OVERPUNCH.get(last);
        } else if (NEGATIVE_OVERPUNCH.containsKey(last)) {
            sign = -sign;
            digits = text.substring(0, text.length() - 1) + NEGATIVE_OVERPUNCH.get(last);
        } else if (Character.isDigit(last)) {
            digits = text;
        } else {
            throw new IllegalArgumentException("Unsupported trailing overpunch char in: '" + raw + "'");
        }

        for (int i = 0; i < digits.length(); i++) {
            if (!Character.isDigit(digits.charAt(i))) {
                throw new IllegalArgumentException("Non-digit character in zoned decimal: '" + raw + "'");
            }
        }

        BigDecimal value = new BigDecimal(digits);
        if (sign < 0) {
            value = value.negate();
        }
        if (scale > 0) {
            value = value.movePointLeft(scale);
        }
        return value;
    }

    /**
     * Compares two fixed-width records field-by-field using the provided schema.
     */
    public static List<FieldDiff> compareRecords(
            String expected, String actual, int lineNumber, List<FieldSpec> schema) {
        List<FieldDiff> diffs = new ArrayList<>();
        for (FieldSpec spec : schema) {
            if (spec.kind() == FieldKind.IGNORE) {
                continue;
            }
            String expSlice = safeSlice(expected, spec.start(), spec.length());
            String actSlice = safeSlice(actual, spec.start(), spec.length());

            if (spec.kind() == FieldKind.NUMERIC) {
                try {
                    BigDecimal expNum = parseZonedDecimal(expSlice, spec.scale());
                    BigDecimal actNum = parseZonedDecimal(actSlice, spec.scale());
                    if (expNum.compareTo(actNum) != 0) {
                        diffs.add(new FieldDiff(
                                lineNumber,
                                spec.name(),
                                expSlice + " (" + expNum + ")",
                                actSlice + " (" + actNum + ")",
                                "numeric value mismatch"));
                    }
                } catch (IllegalArgumentException ex) {
                    diffs.add(new FieldDiff(
                            lineNumber, spec.name(), expSlice, actSlice, "numeric parse error: " + ex.getMessage()));
                }
            } else {
                String expTxt = spec.trim() ? expSlice.trim() : expSlice;
                String actTxt = spec.trim() ? actSlice.trim() : actSlice;
                if (!expTxt.equals(actTxt)) {
                    diffs.add(new FieldDiff(lineNumber, spec.name(), expTxt, actTxt, "text mismatch"));
                }
            }
        }
        return diffs;
    }

    public static List<FieldDiff> compareRecordLists(
            List<String> expected, List<String> actual, List<FieldSpec> schema) {
        List<FieldDiff> diffs = new ArrayList<>();
        int max = Math.max(expected.size(), actual.size());
        for (int i = 0; i < max; i++) {
            int lineNo = i + 1;
            if (i >= expected.size()) {
                diffs.add(new FieldDiff(lineNo, "<eof>", "<missing>", actual.get(i), "extra line in actual"));
            } else if (i >= actual.size()) {
                diffs.add(new FieldDiff(lineNo, "<eof>", expected.get(i), "<missing>", "missing line in actual"));
            } else {
                diffs.addAll(compareRecords(expected.get(i), actual.get(i), lineNo, schema));
            }
        }
        return diffs;
    }

    private static String safeSlice(String line, int start, int length) {
        if (line == null || start >= line.length()) {
            return "";
        }
        int end = Math.min(line.length(), start + length);
        return line.substring(start, end);
    }
}
