package com.carddemo.batch.migration;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.codec.EbcdicCodec;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MigrationRecordFormatsTest {

    private static final CardDemoClock CLOCK =
            CardDemoClock.fixed(LocalDateTime.of(2026, 3, 7, 8, 9, 5, 123_456_789), ZoneOffset.UTC);

    @Test
    void exportTimestampMatchesCbexportStringLayout() {
        assertEquals("2026-03-07 08:09:05.00", MigrationRecordFormats.exportTimestamp(CLOCK));
    }

    @Test
    void cobolCurrentDateIncludesHundredthsAndOffset() {
        assertEquals("2026030708090512+0000", MigrationRecordFormats.cobolCurrentDate(CLOCK));
        CardDemoClock madrid = CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 22, 7, 0), ZoneId.of("Europe/Madrid"));
        assertEquals("2026121422070000+0100", MigrationRecordFormats.cobolCurrentDate(madrid));
    }

    @Test
    void errorRecordIsFixed132ByteEbcdicLayout() {
        byte[] rec = MigrationRecordFormats.formatErrorRecordEbcdic(
                "2026030708090512+0000", "Z", 1_234L, CbimportService.MSG_UNKNOWN_TYPE);
        assertEquals(MigrationRecordFormats.ERROR_RECORD_LENGTH, rec.length);
        assertArrayEquals(EbcdicCodec.encodeFixed("2026030708090512+0000", 26), slice(rec, 0, 26));
        assertEquals((byte) 0x4F, rec[26], "| at offset 26");
        assertEquals((byte) 0xE9, rec[27], "EBCDIC Z");
        assertEquals((byte) 0x4F, rec[28]);
        assertArrayEquals(EbcdicCodec.encode("0001234"), slice(rec, 29, 7));
        assertEquals((byte) 0x4F, rec[36]);
        assertArrayEquals(EbcdicCodec.encodeFixed(CbimportService.MSG_UNKNOWN_TYPE, 50), slice(rec, 37, 50));
        for (int i = 87; i < 132; i++) {
            assertEquals(EbcdicCodec.SPACE_BYTE, rec[i], "filler at " + i);
        }
    }

    @Test
    void errorSequenceKeepsLowOrderSevenDigitsAndMessageIsTruncated() {
        String rec = MigrationRecordFormats.formatErrorRecord("ts", "C", 123_456_789L, "x".repeat(80));
        assertEquals("3456789", rec.substring(29, 36));
        assertEquals("x".repeat(50), rec.substring(37, 87));
        assertEquals(132, rec.length());
    }

    @Test
    void exportSequenceLimitIsPic9of9() {
        assertEquals(999_999_999L, MigrationRecordFormats.MAX_SEQUENCE_NUM);
        assertThrows(IllegalArgumentException.class, () -> EbcdicCodec.padLeftZero(-1L, 7));
    }

    private static byte[] slice(byte[] b, int off, int len) {
        byte[] out = new byte[len];
        System.arraycopy(b, off, out, 0, len);
        return out;
    }
}
