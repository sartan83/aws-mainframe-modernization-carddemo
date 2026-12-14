package com.carddemo.batch.migration;

import com.carddemo.data.codec.ExportRecordCodec;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class MigrationTestData {

    static final int SAMPLE_RECORDS = 500;

    private MigrationTestData() {
    }

    static Path ebcdicDir() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null) {
            Path candidate = dir.resolve("app/data/EBCDIC");
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("app/data/EBCDIC not found above " + Path.of("").toAbsolutePath());
    }

    static Path sampleExportFile() {
        return ebcdicDir().resolve("AWS.M2.CARDDEMO.EXPORT.DATA.PS");
    }

    static byte[] read(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<byte[]> records(byte[] file, int length) {
        if (file.length % length != 0) {
            throw new IllegalArgumentException("File length " + file.length + " is not a multiple of " + length);
        }
        List<byte[]> out = new ArrayList<>();
        for (int off = 0; off < file.length; off += length) {
            out.add(Arrays.copyOfRange(file, off, off + length));
        }
        return out;
    }

    static List<byte[]> exportRecords(Path file) {
        return records(read(file), ExportRecordCodec.RECORD_LENGTH);
    }
}
