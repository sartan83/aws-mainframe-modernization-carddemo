package com.carddemo.data.codec;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/**
 * Lossless COBOL DISPLAY / zoned-decimal codec supporting z/OS EBCDIC overpunch signs
 * ('{' / 'A'-'I' positive, '}' / 'J'-'R' negative) as well as plain ASCII digits.
 */
public final class ZonedDecimalCodec {

    private static final char[] POSITIVE_OVERPUNCH = {'{', 'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I'};
    private static final char[] NEGATIVE_OVERPUNCH = {'}', 'J', 'K', 'L', 'M', 'N', 'O', 'P', 'Q', 'R'};

    private ZonedDecimalCodec() {
    }

    public static BigDecimal decode(String raw, int scale) {
        if (raw == null || raw.isEmpty()) {
            throw new IllegalArgumentException("Zoned decimal input must not be null or empty");
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return BigDecimal.ZERO.setScale(scale, RoundingMode.UNNECESSARY);
        }

        boolean negative = false;
        int start = 0;
        char first = trimmed.charAt(0);
        if (first == '-') {
            negative = true;
            start = 1;
        } else if (first == '+') {
            start = 1;
        }

        StringBuilder digits = new StringBuilder(trimmed.length());
        for (int i = start; i < trimmed.length() - 1; i++) {
            char c = trimmed.charAt(i);
            if (c < '0' || c > '9') {
                throw new IllegalArgumentException("Invalid zoned decimal digit '" + c + "' in: " + raw);
            }
            digits.append(c);
        }

        char last = trimmed.charAt(trimmed.length() - 1);
        if (last >= '0' && last <= '9') {
            digits.append(last);
        } else if (last == '{') {
            digits.append('0');
        } else if (last >= 'A' && last <= 'I') {
            digits.append((char) ('1' + (last - 'A')));
        } else if (last == '}') {
            negative = true;
            digits.append('0');
        } else if (last >= 'J' && last <= 'R') {
            negative = true;
            digits.append((char) ('1' + (last - 'J')));
        } else {
            throw new IllegalArgumentException("Invalid zoned decimal trailing sign char '" + last + "' in: " + raw);
        }

        BigInteger unscaled = new BigInteger(digits.toString());
        if (negative && unscaled.signum() != 0) {
            unscaled = unscaled.negate();
        }
        return new BigDecimal(unscaled, scale);
    }

    public static BigDecimal decode(byte[] ebcdicBytes, int offset, int length, int scale) {
        if (ebcdicBytes == null || offset < 0 || length <= 0 || offset + length > ebcdicBytes.length) {
            throw new IllegalArgumentException("Invalid EBCDIC zoned decimal slice");
        }
        StringBuilder digits = new StringBuilder(length);
        boolean negative = false;
        for (int i = offset; i < offset + length; i++) {
            int b = ebcdicBytes[i] & 0xFF;
            int zone = (b >>> 4) & 0x0F;
            int digit = b & 0x0F;
            if (digit > 9) {
                throw new IllegalArgumentException(String.format("Invalid EBCDIC zoned decimal byte 0x%02X", b));
            }
            if (i == offset + length - 1) {
                if (zone == 0x0D) {
                    negative = true;
                } else if (zone != 0x0C && zone != 0x0F) {
                    throw new IllegalArgumentException(String.format("Invalid EBCDIC zoned sign nibble 0x%02X", b));
                }
            } else if (zone != 0x0F) {
                throw new IllegalArgumentException(String.format("Invalid EBCDIC zoned digit byte 0x%02X", b));
            }
            digits.append((char) ('0' + digit));
        }
        BigInteger unscaled = new BigInteger(digits.toString());
        if (negative && unscaled.signum() != 0) {
            unscaled = unscaled.negate();
        }
        return new BigDecimal(unscaled, scale);
    }

    public static long decodeLong(String raw) {
        return decode(raw, 0).longValueExact();
    }

    public static long decodeLong(byte[] ebcdicBytes, int offset, int length) {
        return decode(ebcdicBytes, offset, length, 0).longValueExact();
    }

    /**
     * Encodes a signed BigDecimal using z/OS EBCDIC overpunch convention ('{'/'A'-'I' or '}'/'J'-'R').
     */
    public static String encode(BigDecimal value, int totalDigits, int scale) {
        BigDecimal scaled = (value == null ? BigDecimal.ZERO : value).setScale(scale, RoundingMode.HALF_UP);
        boolean negative = scaled.signum() < 0;
        String unscaled = scaled.abs().unscaledValue().toString();
        if (unscaled.length() > totalDigits) {
            throw new IllegalArgumentException("Value " + scaled + " exceeds " + totalDigits + " total digits");
        }
        String padded = "0".repeat(totalDigits - unscaled.length()) + unscaled;
        int lastDigit = padded.charAt(totalDigits - 1) - '0';
        char overpunch = negative ? NEGATIVE_OVERPUNCH[lastDigit] : POSITIVE_OVERPUNCH[lastDigit];
        return padded.substring(0, totalDigits - 1) + overpunch;
    }

    /**
     * Encodes an unsigned BigDecimal as plain ASCII digits (no overpunch).
     */
    public static String encodePlain(BigDecimal value, int totalDigits, int scale) {
        BigDecimal scaled = (value == null ? BigDecimal.ZERO : value).setScale(scale, RoundingMode.HALF_UP);
        if (scaled.signum() < 0) {
            throw new IllegalArgumentException("Plain unsigned zoned decimal cannot be negative: " + scaled);
        }
        String unscaled = scaled.unscaledValue().toString();
        if (unscaled.length() > totalDigits) {
            throw new IllegalArgumentException("Value " + scaled + " exceeds " + totalDigits + " total digits");
        }
        return "0".repeat(totalDigits - unscaled.length()) + unscaled;
    }

    /**
     * Encodes a signed BigDecimal directly into EBCDIC CP037 zoned-decimal bytes
     * (0xF0-0xF9 for leading digits, 0xC0-0xC9 positive or 0xD0-0xD9 negative for trailing digit).
     */
    public static byte[] encodeEbcdic(BigDecimal value, int totalDigits, int scale) {
        BigDecimal scaled = (value == null ? BigDecimal.ZERO : value).setScale(scale, RoundingMode.HALF_UP);
        boolean negative = scaled.signum() < 0;
        String unscaled = scaled.abs().unscaledValue().toString();
        if (unscaled.length() > totalDigits) {
            throw new IllegalArgumentException("Value " + scaled + " exceeds " + totalDigits + " total digits");
        }
        String padded = "0".repeat(totalDigits - unscaled.length()) + unscaled;
        byte[] result = new byte[totalDigits];
        for (int i = 0; i < totalDigits - 1; i++) {
            result[i] = (byte) (0xF0 | (padded.charAt(i) - '0'));
        }
        int lastDigit = padded.charAt(totalDigits - 1) - '0';
        int signZone = negative ? 0xD0 : 0xC0;
        result[totalDigits - 1] = (byte) (signZone | lastDigit);
        return result;
    }

    public static byte[] encodeUnsignedEbcdic(long value, int totalDigits) {
        String plain = EbcdicCodec.padLeftZero(value, totalDigits);
        byte[] result = new byte[totalDigits];
        for (int i = 0; i < totalDigits; i++) {
            result[i] = (byte) (0xF0 | (plain.charAt(i) - '0'));
        }
        return result;
    }
}
