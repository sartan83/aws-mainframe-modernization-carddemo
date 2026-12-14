package com.carddemo.data.codec;

import com.carddemo.data.entity.UserSecurityEntity;

/**
 * Fixed-width codec for CSUSR01Y.cpy (RECLN 80).
 */
public final class UserSecurityRecordCodec {

    public static final int RECORD_LENGTH = 80;

    private UserSecurityRecordCodec() {
    }

    public static UserSecurityEntity parseAscii(String line) {
        if (line == null || line.length() < 57) {
            throw new IllegalArgumentException("CSUSR01Y record too short: " + (line == null ? 0 : line.length()));
        }
        return new UserSecurityEntity(
                EbcdicCodec.sliceTrimRight(line, 0, 8),
                EbcdicCodec.sliceTrimRight(line, 8, 20),
                EbcdicCodec.sliceTrimRight(line, 28, 20),
                EbcdicCodec.sliceTrimRight(line, 48, 8),
                EbcdicCodec.sliceTrimRight(line, 56, 1)
        );
    }

    public static UserSecurityEntity parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static UserSecurityEntity parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CSUSR01Y EBCDIC buffer too short");
        }
        return parseAscii(EbcdicCodec.decode(bytes, offset, RECORD_LENGTH));
    }

    public static String formatAscii(UserSecurityEntity entity) {
        return EbcdicCodec.padRight(entity.getUserId(), 8)
                + EbcdicCodec.padRight(entity.getFirstName(), 20)
                + EbcdicCodec.padRight(entity.getLastName(), 20)
                + EbcdicCodec.padRight(entity.getPassword(), 8)
                + EbcdicCodec.padRight(entity.getUserType(), 1)
                + " ".repeat(23);
    }

    public static byte[] formatEbcdic(UserSecurityEntity entity) {
        return EbcdicCodec.encodeFixed(formatAscii(entity), RECORD_LENGTH);
    }
}
