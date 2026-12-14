package com.carddemo.data.codec;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/**
 * Lossless COBOL COMP-3 (packed decimal) codec.
 */
public final class Comp3Codec {

    private Comp3Codec() {
    }

    public static int byteLength(int totalDigits) {
        if (totalDigits <= 0) {
            throw new IllegalArgumentException("totalDigits must be positive: " + totalDigits);
        }
        return (totalDigits / 2) + 1;
    }

    public static BigDecimal decode(byte[] bytes, int offset, int byteLength, int scale) {
        if (bytes == null || offset < 0 || byteLength <= 0 || offset + byteLength > bytes.length) {
            throw new IllegalArgumentException("Invalid COMP-3 byte slice");
        }
        StringBuilder digits = new StringBuilder(byteLength * 2);
        for (int i = offset; i < offset + byteLength - 1; i++) {
            int b = bytes[i] & 0xFF;
            int high = (b >>> 4) & 0x0F;
            int low = b & 0x0F;
            if (high > 9 || low > 9) {
                throw new IllegalArgumentException(String.format("Invalid COMP-3 digit byte 0x%02X", b));
            }
            digits.append((char) ('0' + high));
            digits.append((char) ('0' + low));
        }

        int lastByte = bytes[offset + byteLength - 1] & 0xFF;
        int lastDigit = (lastByte >>> 4) & 0x0F;
        int signNibble = lastByte & 0x0F;
        if (lastDigit > 9) {
            throw new IllegalArgumentException(String.format("Invalid COMP-3 trailing digit byte 0x%02X", lastByte));
        }
        digits.append((char) ('0' + lastDigit));

        boolean negative;
        if (signNibble == 0x0D || signNibble == 0x0B) {
            negative = true;
        } else if (signNibble == 0x0C || signNibble == 0x0F || signNibble == 0x0A || signNibble == 0x0E) {
            negative = false;
        } else {
            throw new IllegalArgumentException(String.format("Invalid COMP-3 sign nibble 0x%02X", lastByte));
        }

        BigInteger unscaled = new BigInteger(digits.toString());
        if (negative && unscaled.signum() != 0) {
            unscaled = unscaled.negate();
        }
        return new BigDecimal(unscaled, scale);
    }

    public static long decodeLong(byte[] bytes, int offset, int byteLength) {
        return decode(bytes, offset, byteLength, 0).longValueExact();
    }

    public static byte[] encode(BigDecimal value, int totalDigits, int scale) {
        return encodeInternal(value, totalDigits, scale, true);
    }

    public static byte[] encodeUnsigned(long value, int totalDigits) {
        if (value < 0) {
            throw new IllegalArgumentException("Unsigned COMP-3 value cannot be negative: " + value);
        }
        return encodeInternal(BigDecimal.valueOf(value), totalDigits, 0, false);
    }

    private static byte[] encodeInternal(BigDecimal value, int totalDigits, int scale, boolean signed) {
        int byteLen = byteLength(totalDigits);
        int capacityDigits = (byteLen * 2) - 1;
        BigDecimal scaled = (value == null ? BigDecimal.ZERO : value).setScale(scale, RoundingMode.HALF_UP);
        boolean negative = scaled.signum() < 0;
        if (!signed && negative) {
            throw new IllegalArgumentException("Unsigned COMP-3 cannot encode negative value: " + scaled);
        }
        String unscaled = scaled.abs().unscaledValue().toString();
        if (unscaled.length() > totalDigits) {
            throw new IllegalArgumentException("Value " + scaled + " exceeds " + totalDigits + " COMP-3 digits");
        }
        String padded = "0".repeat(capacityDigits - unscaled.length()) + unscaled;

        byte[] result = new byte[byteLen];
        int pos = 0;
        for (int i = 0; i < byteLen - 1; i++) {
            int high = padded.charAt(pos++) - '0';
            int low = padded.charAt(pos++) - '0';
            result[i] = (byte) ((high << 4) | low);
        }
        int lastDigit = padded.charAt(pos) - '0';
        int signNibble = !signed ? 0x0F : (negative ? 0x0D : 0x0C);
        result[byteLen - 1] = (byte) ((lastDigit << 4) | signNibble);
        return result;
    }
}
