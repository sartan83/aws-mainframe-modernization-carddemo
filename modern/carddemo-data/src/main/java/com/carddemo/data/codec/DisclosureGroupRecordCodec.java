package com.carddemo.data.codec;

import com.carddemo.data.entity.DisclosureGroupEntity;

/**
 * Fixed-width codec for CVTRA02Y.cpy (RECLN 50).
 */
public final class DisclosureGroupRecordCodec {

    public static final int RECORD_LENGTH = 50;

    private DisclosureGroupRecordCodec() {
    }

    public static DisclosureGroupEntity parseAscii(String line) {
        if (line == null || line.length() < 22) {
            throw new IllegalArgumentException("CVTRA02Y record too short: " + (line == null ? 0 : line.length()));
        }
        return new DisclosureGroupEntity(
                EbcdicCodec.sliceTrimRight(line, 0, 10),
                EbcdicCodec.sliceTrimRight(line, 10, 2),
                (int) ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 12, 4)),
                ZonedDecimalCodec.decode(EbcdicCodec.slice(line, 16, 6), 2)
        );
    }

    public static DisclosureGroupEntity parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static DisclosureGroupEntity parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CVTRA02Y EBCDIC buffer too short");
        }
        return new DisclosureGroupEntity(
                EbcdicCodec.decodeTrimRight(bytes, offset, 10),
                EbcdicCodec.decodeTrimRight(bytes, offset + 10, 2),
                (int) ZonedDecimalCodec.decodeLong(bytes, offset + 12, 4),
                ZonedDecimalCodec.decode(bytes, offset + 16, 6, 2)
        );
    }

    public static String formatAscii(DisclosureGroupEntity e) {
        return EbcdicCodec.padRight(e.getAcctGroupId(), 10)
                + EbcdicCodec.padRight(e.getTranTypeCd(), 2)
                + EbcdicCodec.padLeftZero(e.getTranCatCd(), 4)
                + ZonedDecimalCodec.encode(e.getIntRate(), 6, 2)
                + " ".repeat(28);
    }

    public static byte[] formatEbcdic(DisclosureGroupEntity e) {
        return EbcdicCodec.encodeFixed(formatAscii(e), RECORD_LENGTH);
    }
}
