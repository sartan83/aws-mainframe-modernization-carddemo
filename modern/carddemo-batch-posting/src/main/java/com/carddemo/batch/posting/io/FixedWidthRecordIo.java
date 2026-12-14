package com.carddemo.batch.posting.io;

import com.carddemo.data.codec.EbcdicCodec;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Fixed-width and line-sequential ASCII I/O utilities for mainframe batch datasets.
 */
public final class FixedWidthRecordIo {

    private static final DateTimeFormatter DB2_TS_PREFIX = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH.mm.ss.SS");

    private FixedWidthRecordIo() {
    }

    /**
     * Formats a timestamp identically to {@code CBTRN02C.cbl}'s {@code Z-GET-DB2-FORMAT-TIMESTAMP}:
     * {@code YYYY-MM-DD-HH.MM.SS.CC0000} (26 characters, centisecond precision + {@code 0000}).
     */
    public static String formatDb2Timestamp(LocalDateTime dateTime) {
        return dateTime.format(DB2_TS_PREFIX) + "0000";
    }

    /**
     * Reads records from either a line-sequential ASCII file (newline-delimited) or
     * an un-delimited fixed-width sequential file (as used by GnuCOBOL {@code ORGANIZATION IS SEQUENTIAL}).
     * Each returned record is padded or sliced to exactly {@code recordLength} characters.
     */
    public static List<String> readRecords(Path path, int recordLength) throws IOException {
        byte[] raw = Files.readAllBytes(path);
        if (raw.length == 0) {
            return List.of();
        }
        String content = new String(raw, StandardCharsets.ISO_8859_1);
        boolean hasNewline = content.indexOf('\n') >= 0 || content.indexOf('\r') >= 0;
        List<String> records = new ArrayList<>();
        if (hasNewline) {
            String[] lines = content.split("\\r?\\n", -1);
            int limit = lines.length;
            if (limit > 0 && lines[limit - 1].isEmpty()) {
                limit--;
            }
            for (int i = 0; i < limit; i++) {
                String line = lines[i];
                if (line.isEmpty()) {
                    continue;
                }
                records.add(EbcdicCodec.padRight(line, recordLength));
            }
        } else {
            int offset = 0;
            while (offset < content.length()) {
                int end = Math.min(offset + recordLength, content.length());
                records.add(EbcdicCodec.padRight(content.substring(offset, end), recordLength));
                offset += recordLength;
            }
        }
        return records;
    }

    /**
     * Writes fixed-width un-delimited records (exact {@code recordLength} bytes each, no newlines),
     * matching GnuCOBOL {@code ORGANIZATION IS SEQUENTIAL} outputs ({@code DALYREJS}, {@code TRANREPT}).
     */
    public static void writeFixedSequential(Path path, List<String> records, int recordLength) throws IOException {
        ensureParentDirectory(path);
        try (OutputStream out = Files.newOutputStream(path)) {
            for (String record : records) {
                String fixed = EbcdicCodec.padRight(record, recordLength);
                out.write(fixed.getBytes(StandardCharsets.ISO_8859_1));
            }
        }
    }

    /**
     * Writes newline-delimited fixed-width records ({@code recordLength} bytes + {@code \n}),
     * matching {@code app/data/ASCII/*.txt} and {@code tools/golden/compare.py}.
     */
    public static void writeLineSequential(Path path, List<String> records, int recordLength) throws IOException {
        ensureParentDirectory(path);
        try (OutputStream out = Files.newOutputStream(path)) {
            for (String record : records) {
                String fixed = EbcdicCodec.padRight(record, recordLength);
                out.write(fixed.getBytes(StandardCharsets.ISO_8859_1));
                out.write('\n');
            }
        }
    }

    public static void ensureParentDirectory(Path path) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }
}
