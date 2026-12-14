package com.carddemo.batch.migration;

import com.carddemo.data.codec.BinaryCompCodec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.ExportRecordCodec;
import com.carddemo.data.codec.ExportRecordCodec.ExportRecord;
import com.carddemo.data.entity.CardXrefEntity;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Byte-level checks of the CVEXPORT copybook layout against the legacy sample export file. */
class CvexportLayoutTest {

    @Test
    void sampleFileIsFixed500ByteRecordsInCbexportTypeOrder() {
        byte[] file = MigrationTestData.read(MigrationTestData.sampleExportFile());
        assertEquals(500 * MigrationTestData.SAMPLE_RECORDS, file.length);
        List<byte[]> records = MigrationTestData.records(file, ExportRecordCodec.RECORD_LENGTH);

        Map<String, Integer> counts = new LinkedHashMap<>();
        for (byte[] r : records) {
            counts.merge(EbcdicCodec.decode(r, 0, 1), 1, Integer::sum);
        }
        assertEquals(Map.of("C", 50, "A", 50, "X", 50, "T", 300, "D", 50), counts);
        assertEquals(List.of("C", "A", "X", "T", "D"), List.copyOf(counts.keySet()));
    }

    @Test
    void headerFieldsSitAtCopybookOffsets() {
        List<byte[]> records = MigrationTestData.exportRecords(MigrationTestData.sampleExportFile());
        long previous = 0;
        for (byte[] r : records) {
            assertEquals("2025-09-28 22:53:40.000000", EbcdicCodec.decode(r, 1, 26));
            long seq = BinaryCompCodec.decodeUnsigned(r, 27, 4);
            assertTrue(seq > previous, "EXPORT-SEQUENCE-NUM ascending");
            previous = seq;
            assertEquals("0001", EbcdicCodec.decode(r, 31, 4));
            assertEquals("NORTH", EbcdicCodec.decode(r, 35, 5));
        }
        byte[] first = records.get(0);
        assertEquals((byte) 0xC3, first[0], "EBCDIC C");
        assertArrayEquals(new byte[]{0, 0, 0, 1}, slice(first, 27, 4), "PIC 9(9) COMP is big-endian 4 bytes");
        assertArrayEquals(new byte[]{(byte) 0xF0, (byte) 0xF0, (byte) 0xF0, (byte) 0xF1}, slice(first, 31, 4));
    }

    @Test
    void everySampleRecordRoundTripsByteForByteThroughCodec() {
        List<byte[]> records = MigrationTestData.exportRecords(MigrationTestData.sampleExportFile());
        for (int i = 0; i < records.size(); i++) {
            byte[] original = records.get(i);
            ExportRecord parsed = ExportRecordCodec.parseEbcdic(original);
            assertArrayEquals(original, ExportRecordCodec.formatEbcdic(parsed), "record " + (i + 1));
        }
    }

    @Test
    void xrefPayloadOffsetsFollowExportCardXrefData() {
        CardXrefEntity xref = new CardXrefEntity();
        xref.setCardNum("4111222233334444");
        xref.setCustId(123_456_789L);
        xref.setAcctId(98_765_432_101L);
        byte[] rec = ExportRecordCodec.formatEbcdic(ExportRecord.ofCardXref(
                "2026-12-14 10:15:30.00", 7, MigrationRecordFormats.BRANCH_ID, MigrationRecordFormats.REGION_CODE, xref));

        assertEquals(500, rec.length);
        assertEquals((byte) 0xE7, rec[0], "EBCDIC X");
        assertEquals("2026-12-14 10:15:30.00    ", EbcdicCodec.decode(rec, 1, 26));
        assertArrayEquals(new byte[]{0, 0, 0, 7}, slice(rec, 27, 4));
        assertEquals("4111222233334444", EbcdicCodec.decode(rec, 40, 16));
        assertEquals("123456789", EbcdicCodec.decode(rec, 56, 9), "EXP-XREF-CUST-ID PIC 9(09) zoned");
        assertArrayEquals(BinaryCompCodec.encode(98_765_432_101L, 8), slice(rec, 65, 8),
                "EXP-XREF-ACCT-ID PIC 9(11) COMP is 8 bytes at offset 65");
        for (int i = 73; i < 500; i++) {
            assertEquals(EbcdicCodec.SPACE_BYTE, rec[i], "FILLER X(427) at " + i);
        }
        ExportRecord parsed = ExportRecordCodec.parseEbcdic(rec);
        assertEquals(98_765_432_101L, parsed.cardXref().getAcctId());
    }

    private static byte[] slice(byte[] b, int off, int len) {
        byte[] out = new byte[len];
        System.arraycopy(b, off, out, 0, len);
        return out;
    }
}
