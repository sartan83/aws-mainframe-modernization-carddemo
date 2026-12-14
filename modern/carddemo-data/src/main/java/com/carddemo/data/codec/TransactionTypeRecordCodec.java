package com.carddemo.data.codec;

import com.carddemo.data.entity.TransactionTypeEntity;

/**
 * Fixed-width codec for CVTRA03Y.cpy (RECLN 60).
 */
public final class TransactionTypeRecordCodec {

    public static final int RECORD_LENGTH = 60;

    private TransactionTypeRecordCodec() {
    }

    public static TransactionTypeEntity parseAscii(String line) {
        if (line == null || line.length() < 52) {
            throw new IllegalArgumentException("CVTRA03Y record too short: " + (line == null ? 0 : line.length()));
        }
        return new TransactionTypeEntity(
                EbcdicCodec.sliceTrimRight(line, 0, 2),
                EbcdicCodec.sliceTrimRight(line, 2, 50)
        );
    }

    public static TransactionTypeEntity parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static TransactionTypeEntity parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CVTRA03Y EBCDIC buffer too short");
        }
        return parseAscii(EbcdicCodec.decode(bytes, offset, RECORD_LENGTH));
    }

    public static String formatAscii(TransactionTypeEntity e) {
        return EbcdicCodec.padRight(e.getTranType(), 2)
                + EbcdicCodec.padRight(e.getTranTypeDesc(), 50)
                + " ".repeat(8);
    }

    public static byte[] formatEbcdic(TransactionTypeEntity e) {
        return EbcdicCodec.encodeFixed(formatAscii(e), RECORD_LENGTH);
    }
}
