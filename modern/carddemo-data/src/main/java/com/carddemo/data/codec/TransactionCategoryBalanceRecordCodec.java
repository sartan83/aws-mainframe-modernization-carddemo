package com.carddemo.data.codec;

import com.carddemo.data.entity.TransactionCategoryBalanceEntity;

/**
 * Fixed-width codec for CVTRA01Y.cpy (RECLN 50).
 */
public final class TransactionCategoryBalanceRecordCodec {

    public static final int RECORD_LENGTH = 50;

    private TransactionCategoryBalanceRecordCodec() {
    }

    public static TransactionCategoryBalanceEntity parseAscii(String line) {
        if (line == null || line.length() < 28) {
            throw new IllegalArgumentException("CVTRA01Y record too short: " + (line == null ? 0 : line.length()));
        }
        return new TransactionCategoryBalanceEntity(
                ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 0, 11)),
                EbcdicCodec.sliceTrimRight(line, 11, 2),
                (int) ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 13, 4)),
                ZonedDecimalCodec.decode(EbcdicCodec.slice(line, 17, 11), 2)
        );
    }

    public static TransactionCategoryBalanceEntity parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static TransactionCategoryBalanceEntity parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CVTRA01Y EBCDIC buffer too short");
        }
        return new TransactionCategoryBalanceEntity(
                ZonedDecimalCodec.decodeLong(bytes, offset, 11),
                EbcdicCodec.decodeTrimRight(bytes, offset + 11, 2),
                (int) ZonedDecimalCodec.decodeLong(bytes, offset + 13, 4),
                ZonedDecimalCodec.decode(bytes, offset + 17, 11, 2)
        );
    }

    public static String formatAscii(TransactionCategoryBalanceEntity e) {
        return EbcdicCodec.padLeftZero(e.getAcctId(), 11)
                + EbcdicCodec.padRight(e.getTranTypeCd(), 2)
                + EbcdicCodec.padLeftZero(e.getTranCatCd(), 4)
                + ZonedDecimalCodec.encode(e.getTranCatBal(), 11, 2)
                + " ".repeat(22);
    }

    public static byte[] formatEbcdic(TransactionCategoryBalanceEntity e) {
        return EbcdicCodec.encodeFixed(formatAscii(e), RECORD_LENGTH);
    }
}
