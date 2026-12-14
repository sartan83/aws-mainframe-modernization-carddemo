package com.carddemo.data.codec;

import com.carddemo.data.entity.CardXrefEntity;

/**
 * Fixed-width codec for CVACT03Y.cpy (RECLN 50; ASCII sample files omit the 14-byte trailing filler).
 */
public final class CardXrefRecordCodec {

    public static final int RECORD_LENGTH = 50;
    public static final int MIN_LENGTH = 36;

    private CardXrefRecordCodec() {
    }

    public static CardXrefEntity parseAscii(String line) {
        if (line == null || line.length() < MIN_LENGTH) {
            throw new IllegalArgumentException("CVACT03Y record too short: " + (line == null ? 0 : line.length()));
        }
        return new CardXrefEntity(
                EbcdicCodec.sliceTrimRight(line, 0, 16),
                ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 16, 9)),
                ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 25, 11))
        );
    }

    public static CardXrefEntity parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static CardXrefEntity parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CVACT03Y EBCDIC buffer too short");
        }
        return parseAscii(EbcdicCodec.decode(bytes, offset, RECORD_LENGTH));
    }

    public static String formatAscii(CardXrefEntity e) {
        return EbcdicCodec.padRight(e.getCardNum(), 16)
                + EbcdicCodec.padLeftZero(e.getCustId(), 9)
                + EbcdicCodec.padLeftZero(e.getAcctId(), 11)
                + " ".repeat(14);
    }

    public static byte[] formatEbcdic(CardXrefEntity e) {
        return EbcdicCodec.encodeFixed(formatAscii(e), RECORD_LENGTH);
    }
}
