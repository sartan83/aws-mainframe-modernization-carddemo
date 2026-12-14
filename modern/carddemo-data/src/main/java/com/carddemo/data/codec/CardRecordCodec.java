package com.carddemo.data.codec;

import com.carddemo.data.entity.CardEntity;

/**
 * Fixed-width codec for CVACT02Y.cpy (RECLN 150).
 */
public final class CardRecordCodec {

    public static final int RECORD_LENGTH = 150;

    private CardRecordCodec() {
    }

    public static CardEntity parseAscii(String line) {
        if (line == null || line.length() < 91) {
            throw new IllegalArgumentException("CVACT02Y record too short: " + (line == null ? 0 : line.length()));
        }
        return new CardEntity(
                EbcdicCodec.sliceTrimRight(line, 0, 16),
                ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 16, 11)),
                (int) ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 27, 3)),
                EbcdicCodec.sliceTrimRight(line, 30, 50),
                EbcdicCodec.sliceTrimRight(line, 80, 10),
                EbcdicCodec.slice(line, 90, 1)
        );
    }

    public static CardEntity parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static CardEntity parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CVACT02Y EBCDIC buffer too short");
        }
        return parseAscii(EbcdicCodec.decode(bytes, offset, RECORD_LENGTH));
    }

    public static String formatAscii(CardEntity e) {
        return EbcdicCodec.padRight(e.getCardNum(), 16)
                + EbcdicCodec.padLeftZero(e.getAcctId(), 11)
                + EbcdicCodec.padLeftZero(e.getCvvCd() == null ? 0 : e.getCvvCd(), 3)
                + EbcdicCodec.padRight(e.getEmbossedName(), 50)
                + EbcdicCodec.padRight(e.getExpirationDate(), 10)
                + EbcdicCodec.padRight(e.getActiveStatus(), 1)
                + " ".repeat(59);
    }

    public static byte[] formatEbcdic(CardEntity e) {
        return EbcdicCodec.encodeFixed(formatAscii(e), RECORD_LENGTH);
    }
}
