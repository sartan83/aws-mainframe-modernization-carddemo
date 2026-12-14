package com.carddemo.data.codec;

import java.nio.charset.Charset;
import java.util.Arrays;

/**
 * Deterministic EBCDIC IBM037 (CP037) codec with explicit support for mainframe
 * HIGH-VALUES (X'FF' -> U+009F in CP037) and LOW-VALUES (X'00') placeholders.
 */
public final class EbcdicCodec {

    public static final Charset CP037 = Charset.forName("IBM037");
    public static final byte HIGH_VALUES_BYTE = (byte) 0xFF;
    public static final char HIGH_VALUES_CHAR = '\u009F';
    public static final byte LOW_VALUES_BYTE = (byte) 0x00;
    public static final char LOW_VALUES_CHAR = '\u0000';
    public static final byte SPACE_BYTE = (byte) 0x40;

    private EbcdicCodec() {
    }

    public static String decode(byte[] bytes) {
        return new String(bytes, CP037);
    }

    public static String decode(byte[] bytes, int offset, int length) {
        return new String(bytes, offset, length, CP037);
    }

    public static String decodeTrimRight(byte[] bytes, int offset, int length) {
        return trimRight(decode(bytes, offset, length));
    }

    public static byte[] encode(String value) {
        return (value == null ? "" : value).getBytes(CP037);
    }

    public static byte[] encodeFixed(String value, int length) {
        byte[] result = new byte[length];
        Arrays.fill(result, SPACE_BYTE);
        if (value == null || value.isEmpty()) {
            return result;
        }
        byte[] encoded = value.getBytes(CP037);
        int copyLen = Math.min(encoded.length, length);
        System.arraycopy(encoded, 0, result, 0, copyLen);
        return result;
    }

    public static void writeFixed(byte[] target, int offset, int length, String value) {
        byte[] field = encodeFixed(value, length);
        System.arraycopy(field, 0, target, offset, length);
    }

    public static boolean isHighValues(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return false;
        }
        for (byte b : bytes) {
            if (b != HIGH_VALUES_BYTE) {
                return false;
            }
        }
        return true;
    }

    public static boolean isHighValues(String decoded) {
        if (decoded == null || decoded.isEmpty()) {
            return false;
        }
        for (int i = 0; i < decoded.length(); i++) {
            if (decoded.charAt(i) != HIGH_VALUES_CHAR) {
                return false;
            }
        }
        return true;
    }

    public static byte[] highValuesBytes(int length) {
        byte[] result = new byte[length];
        Arrays.fill(result, HIGH_VALUES_BYTE);
        return result;
    }

    public static String highValuesString(int length) {
        return String.valueOf(HIGH_VALUES_CHAR).repeat(length);
    }

    public static boolean isLowValues(byte[] bytes) {
        return bytes != null && bytes.length > 0 && isLowValues(bytes, 0, bytes.length);
    }

    public static boolean isLowValues(byte[] bytes, int offset, int length) {
        if (bytes == null || length <= 0 || offset + length > bytes.length) {
            return false;
        }
        for (int i = offset; i < offset + length; i++) {
            if (bytes[i] != LOW_VALUES_BYTE) {
                return false;
            }
        }
        return true;
    }

    public static boolean isLowValues(String decoded) {
        if (decoded == null || decoded.isEmpty()) {
            return false;
        }
        for (int i = 0; i < decoded.length(); i++) {
            if (decoded.charAt(i) != LOW_VALUES_CHAR) {
                return false;
            }
        }
        return true;
    }

    /**
     * Detects mainframe LOW-VALUES placeholder records such as DALYTRAN.PS.INIT
     * where the primary key prefix is filled with X'00' bytes even if trailing filler
     * contains a sequence number.
     */
    public static boolean isLowValuesPlaceholder(byte[] record, int keyLength) {
        if (record == null || record.length < keyLength || keyLength <= 0) {
            return false;
        }
        return isLowValues(record, 0, keyLength);
    }

    public static boolean isLowValuesPlaceholder(String record, int keyLength) {
        if (record == null || record.length() < keyLength || keyLength <= 0) {
            return false;
        }
        return isLowValues(record.substring(0, keyLength));
    }

    public static String padRight(String value, int length) {
        String s = value == null ? "" : value;
        if (s.length() >= length) {
            return s.substring(0, length);
        }
        return s + " ".repeat(length - s.length());
    }

    public static String padLeftZero(long value, int length) {
        if (value < 0) {
            throw new IllegalArgumentException("Expected non-negative value, got: " + value);
        }
        String digits = Long.toString(value);
        if (digits.length() > length) {
            throw new IllegalArgumentException("Value " + value + " exceeds width " + length);
        }
        return "0".repeat(length - digits.length()) + digits;
    }

    public static String padLeftZero(String value, int length) {
        String s = value == null ? "" : value.trim();
        if (s.length() >= length) {
            return s.substring(0, length);
        }
        return "0".repeat(length - s.length()) + s;
    }

    public static String slice(String record, int start, int length) {
        if (record == null || start >= record.length()) {
            return "";
        }
        int end = Math.min(start + length, record.length());
        return record.substring(start, end);
    }

    public static String sliceTrimRight(String record, int start, int length) {
        return trimRight(slice(record, start, length));
    }

    public static String trimRight(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == ' ') {
            end--;
        }
        return s.substring(0, end);
    }
}
