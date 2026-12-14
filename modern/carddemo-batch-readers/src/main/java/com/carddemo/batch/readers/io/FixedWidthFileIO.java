package com.carddemo.batch.readers.io;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Fixed-width ASCII (line-delimited) and EBCDIC (fixed-length binary) file I/O helpers.
 */
public final class FixedWidthFileIO {

    private FixedWidthFileIO() {
    }

    public static <T> List<T> readAsciiLines(Path path, Function<String, T> parser) throws IOException {
        List<String> lines = Files.readAllLines(path, StandardCharsets.ISO_8859_1);
        List<T> results = new ArrayList<>(lines.size());
        for (String line : lines) {
            if (line.isEmpty()) {
                continue;
            }
            T parsed = parser.apply(line);
            if (parsed != null) {
                results.add(parsed);
            }
        }
        return results;
    }

    public static <T> List<T> readEbcdicRecords(
            Path path,
            int recordLength,
            BiFunction<byte[], Integer, T> parser) throws IOException {
        byte[] all = Files.readAllBytes(path);
        if (all.length % recordLength != 0) {
            throw new IllegalArgumentException(
                    "EBCDIC file " + path + " size " + all.length + " is not a multiple of record length " + recordLength);
        }
        int count = all.length / recordLength;
        List<T> results = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            T parsed = parser.apply(all, i * recordLength);
            if (parsed != null) {
                results.add(parsed);
            }
        }
        return results;
    }

    public static void writeAsciiLines(Path path, List<String> lines) throws IOException {
        ensureParentDirectory(path);
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append(line).append('\n');
        }
        Files.writeString(path, sb.toString(), StandardCharsets.ISO_8859_1);
    }

    public static void writeBinaryRecords(Path path, List<byte[]> records) throws IOException {
        ensureParentDirectory(path);
        try (OutputStream out = Files.newOutputStream(path)) {
            for (byte[] rec : records) {
                out.write(rec);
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
