package com.carddemo.batch.migration;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.codec.EbcdicCodec;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Fixed-format values shared by CBEXPORT/CBIMPORT: the CVEXPORT header constants, the export
 * timestamp built in CBEXPORT 1050-GENERATE-TIMESTAMP, and the 132-byte ERROUT record of CBIMPORT.
 */
public final class MigrationRecordFormats {

    public static final String BRANCH_ID = "0001";
    public static final String REGION_CODE = "NORTH";
    public static final long MAX_SEQUENCE_NUM = 999_999_999L;

    public static final int ERROR_RECORD_LENGTH = 132;
    public static final int ERROR_TIMESTAMP_LENGTH = 26;
    public static final int ERROR_MESSAGE_LENGTH = 50;
    private static final long ERROR_SEQUENCE_MODULUS = 10_000_000L;

    private static final DateTimeFormatter EXPORT_TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter CURRENT_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final DateTimeFormatter CURRENT_DATE_OFFSET = DateTimeFormatter.ofPattern("xx");

    private MigrationRecordFormats() {
    }

    /** {@code STRING WS-EXPORT-DATE ' ' WS-EXPORT-TIME '.00'}: "YYYY-MM-DD HH:MM:SS.00", space padded to 26. */
    public static String exportTimestamp(CardDemoClock clock) {
        return clock.now().format(EXPORT_TS) + ".00";
    }

    /** {@code FUNCTION CURRENT-DATE}: YYYYMMDDHHMMSShh followed by the +HHMM UTC offset (21 chars). */
    public static String cobolCurrentDate(CardDemoClock clock) {
        ZonedDateTime now = ZonedDateTime.now(clock.clock());
        int hundredths = now.getNano() / 10_000_000;
        return now.format(CURRENT_DATE) + String.format("%02d", hundredths) + now.format(CURRENT_DATE_OFFSET);
    }

    /** WS-ERROR-RECORD: ERR-TIMESTAMP X(26) '|' ERR-RECORD-TYPE X(1) '|' ERR-SEQUENCE 9(7) '|' ERR-MESSAGE X(50). */
    public static String formatErrorRecord(String timestamp, String recordType, long sequenceNum, String message) {
        String record = EbcdicCodec.padRight(timestamp, ERROR_TIMESTAMP_LENGTH)
                + '|' + EbcdicCodec.padRight(recordType, 1)
                + '|' + EbcdicCodec.padLeftZero(Math.floorMod(sequenceNum, ERROR_SEQUENCE_MODULUS), 7)
                + '|' + EbcdicCodec.padRight(message, ERROR_MESSAGE_LENGTH);
        return EbcdicCodec.padRight(record, ERROR_RECORD_LENGTH);
    }

    public static byte[] formatErrorRecordEbcdic(String timestamp, String recordType, long sequenceNum, String message) {
        return EbcdicCodec.encodeFixed(formatErrorRecord(timestamp, recordType, sequenceNum, message), ERROR_RECORD_LENGTH);
    }
}
