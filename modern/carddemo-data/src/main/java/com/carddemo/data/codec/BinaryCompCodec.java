package com.carddemo.data.codec;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * COBOL COMP / BINARY big-endian integer codec (2, 4, or 8 bytes).
 */
public final class BinaryCompCodec {

    private BinaryCompCodec() {
    }

    public static int byteLength(int totalDigits) {
        if (totalDigits <= 0 || totalDigits > 18) {
            throw new IllegalArgumentException("Unsupported COMP digit width: " + totalDigits);
        }
        if (totalDigits <= 4) {
            return 2;
        }
        if (totalDigits <= 9) {
            return 4;
        }
        return 8;
    }

    public static long decodeSigned(byte[] bytes, int offset, int byteLength) {
        validateSlice(bytes, offset, byteLength);
        return switch (byteLength) {
            case 2 -> (short) (((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF));
            case 4 -> ((long) bytes[offset] << 24)
                    | ((long) (bytes[offset + 1] & 0xFF) << 16)
                    | ((long) (bytes[offset + 2] & 0xFF) << 8)
                    | ((long) (bytes[offset + 3] & 0xFF));
            case 8 -> ((long) bytes[offset] << 56)
                    | ((long) (bytes[offset + 1] & 0xFF) << 48)
                    | ((long) (bytes[offset + 2] & 0xFF) << 40)
                    | ((long) (bytes[offset + 3] & 0xFF) << 32)
                    | ((long) (bytes[offset + 4] & 0xFF) << 24)
                    | ((long) (bytes[offset + 5] & 0xFF) << 16)
                    | ((long) (bytes[offset + 6] & 0xFF) << 8)
                    | ((long) (bytes[offset + 7] & 0xFF));
            default -> throw new IllegalArgumentException("Unsupported COMP byte length: " + byteLength);
        };
    }

    public static long decodeUnsigned(byte[] bytes, int offset, int byteLength) {
        validateSlice(bytes, offset, byteLength);
        return switch (byteLength) {
            case 2 -> ((bytes[offset] & 0xFFL) << 8) | (bytes[offset + 1] & 0xFFL);
            case 4 -> ((bytes[offset] & 0xFFL) << 24)
                    | ((bytes[offset + 1] & 0xFFL) << 16)
                    | ((bytes[offset + 2] & 0xFFL) << 8)
                    | (bytes[offset + 3] & 0xFFL);
            case 8 -> decodeSigned(bytes, offset, 8);
            default -> throw new IllegalArgumentException("Unsupported COMP byte length: " + byteLength);
        };
    }

    public static BigDecimal decodeBigDecimal(byte[] bytes, int offset, int byteLength, int scale) {
        return BigDecimal.valueOf(decodeSigned(bytes, offset, byteLength), scale);
    }

    public static byte[] encode(long value, int byteLength) {
        byte[] result = new byte[byteLength];
        switch (byteLength) {
            case 2 -> {
                result[0] = (byte) (value >>> 8);
                result[1] = (byte) value;
            }
            case 4 -> {
                result[0] = (byte) (value >>> 24);
                result[1] = (byte) (value >>> 16);
                result[2] = (byte) (value >>> 8);
                result[3] = (byte) value;
            }
            case 8 -> {
                for (int i = 0; i < 8; i++) {
                    result[i] = (byte) (value >>> (56 - (i * 8)));
                }
            }
            default -> throw new IllegalArgumentException("Unsupported COMP byte length: " + byteLength);
        }
        return result;
    }

    public static byte[] encodeBigDecimal(BigDecimal value, int byteLength, int scale) {
        BigDecimal scaled = (value == null ? BigDecimal.ZERO : value).setScale(scale, RoundingMode.HALF_UP);
        return encode(scaled.unscaledValue().longValueExact(), byteLength);
    }

    private static void validateSlice(byte[] bytes, int offset, int byteLength) {
        if (bytes == null || offset < 0 || byteLength <= 0 || offset + byteLength > bytes.length) {
            throw new IllegalArgumentException("Invalid COMP byte slice");
        }
    }
}
