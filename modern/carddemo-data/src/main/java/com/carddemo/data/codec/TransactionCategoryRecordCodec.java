package com.carddemo.data.codec;

import com.carddemo.data.entity.TransactionCategoryEntity;

/**
 * Fixed-width codec for CVTRA04Y.cpy (RECLN 60).
 */
public final class TransactionCategoryRecordCodec {

    public static final int RECORD_LENGTH = 60;

    private TransactionCategoryRecordCodec() {
    }

    public static TransactionCategoryEntity parseAscii(String line) {
        if (line == null || line.length() < 56) {
            throw new IllegalArgumentException("CVTRA04Y record too short: " + (line == null ? 0 : line.length()));
        }
        return new TransactionCategoryEntity(
                EbcdicCodec.sliceTrimRight(line, 0, 2),
                (int) ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 2, 4)),
                EbcdicCodec.sliceTrimRight(line, 6, 50)
        );
    }

    public static TransactionCategoryEntity parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static TransactionCategoryEntity parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CVTRA04Y EBCDIC buffer too short");
        }
        return parseAscii(EbcdicCodec.decode(bytes, offset, RECORD_LENGTH));
    }

    public static String formatAscii(TransactionCategoryEntity e) {
        return EbcdicCodec.padRight(e.getTranType(), 2)
                + EbcdicCodec.padLeftZero(e.getTranCatCd(), 4)
                + EbcdicCodec.padRight(e.getTranCatTypeDesc(), 50)
                + " ".repeat(4);
    }

    public static byte[] formatEbcdic(TransactionCategoryEntity e) {
        return EbcdicCodec.encodeFixed(formatAscii(e), RECORD_LENGTH);
    }
}
