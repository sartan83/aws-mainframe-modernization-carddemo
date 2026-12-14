package com.carddemo.batch.statements;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight zero-dependency PDF 1.4 generator porting {@code TXT2PDF1.JCL}.
 * Renders 80-column monospace statements in standard PDF Type1 {@code Courier} font
 * across one or more US-Letter pages.
 */
public final class StatementPdfWriter {

    private static final int PAGE_WIDTH = 612;
    private static final int PAGE_HEIGHT = 792;
    private static final int MARGIN_LEFT = 36;
    private static final int START_Y = 756;
    private static final int FONT_SIZE = 9;
    private static final int LINE_LEADING = 11;
    private static final int LINES_PER_PAGE = 64;

    private StatementPdfWriter() {
    }

    public static byte[] render(List<String> textLines) {
        List<List<String>> pages = paginate(textLines);
        return buildPdf(pages);
    }

    public static byte[] writeToFile(List<String> textLines, Path outputPath) {
        byte[] pdfBytes = render(textLines);
        try {
            if (outputPath.getParent() != null) {
                Files.createDirectories(outputPath.getParent());
            }
            Files.write(outputPath, pdfBytes);
            return pdfBytes;
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed writing statement PDF to " + outputPath, ex);
        }
    }

    private static List<List<String>> paginate(List<String> lines) {
        List<List<String>> pages = new ArrayList<>();
        if (lines == null || lines.isEmpty()) {
            pages.add(List.of(""));
            return pages;
        }
        List<String> current = new ArrayList<>();
        for (String line : lines) {
            boolean startsNewStatement = line.contains("START OF STATEMENT") && !current.isEmpty();
            if (startsNewStatement || current.size() >= LINES_PER_PAGE) {
                pages.add(current);
                current = new ArrayList<>();
            }
            current.add(line);
        }
        if (!current.isEmpty()) {
            pages.add(current);
        }
        return pages;
    }

    private static byte[] buildPdf(List<List<String>> pages) {
        // Object layout:
        // 1: Catalog
        // 2: Pages
        // 3: Font (Courier)
        // For each page i (0-based):
        //   4 + 2*i: Page object
        //   5 + 2*i: Content stream object
        int pageCount = pages.size();
        int totalObjects = 3 + pageCount * 2;
        List<Integer> offsets = new ArrayList<>(totalObjects + 1);
        offsets.add(0); // object 0 is free head

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeAscii(out, "%PDF-1.4\n");

        // 1: Catalog
        offsets.add(out.size());
        writeAscii(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        // 2: Pages
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pageCount; i++) {
            if (i > 0) {
                kids.append(' ');
            }
            kids.append(4 + i * 2).append(" 0 R");
        }
        offsets.add(out.size());
        writeAscii(out, "2 0 obj\n<< /Type /Pages /Kids [" + kids + "] /Count " + pageCount + " >>\nendobj\n");

        // 3: Font
        offsets.add(out.size());
        writeAscii(out, "3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Courier >>\nendobj\n");

        // Page + Content pairs
        for (int i = 0; i < pageCount; i++) {
            int pageObjId = 4 + i * 2;
            int contentObjId = 5 + i * 2;
            byte[] streamBytes = buildPageStream(pages.get(i));

            offsets.add(out.size());
            writeAscii(out, pageObjId + " 0 obj\n"
                    + "<< /Type /Page /Parent 2 0 R "
                    + "/MediaBox [0 0 " + PAGE_WIDTH + " " + PAGE_HEIGHT + "] "
                    + "/Resources << /Font << /F1 3 0 R >> >> "
                    + "/Contents " + contentObjId + " 0 R >>\n"
                    + "endobj\n");

            offsets.add(out.size());
            writeAscii(out, contentObjId + " 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n");
            out.writeBytes(streamBytes);
            writeAscii(out, "\nendstream\nendobj\n");
        }

        int xrefOffset = out.size();
        writeAscii(out, "xref\n0 " + (totalObjects + 1) + "\n");
        writeAscii(out, "0000000000 65535 f \n");
        for (int objId = 1; objId <= totalObjects; objId++) {
            writeAscii(out, String.format("%010d 00000 n \n", offsets.get(objId)));
        }

        writeAscii(out, "trailer\n<< /Size " + (totalObjects + 1) + " /Root 1 0 R >>\n"
                + "startxref\n" + xrefOffset + "\n%%EOF\n");
        return out.toByteArray();
    }

    private static byte[] buildPageStream(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        sb.append("BT\n");
        sb.append("/F1 ").append(FONT_SIZE).append(" Tf\n");
        sb.append(LINE_LEADING).append(" TL\n");
        sb.append(MARGIN_LEFT).append(' ').append(START_Y).append(" Td\n");
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                sb.append("T*\n");
            }
            sb.append('(').append(escapePdfString(lines.get(i))).append(") Tj\n");
        }
        sb.append("ET");
        return sb.toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    private static String escapePdfString(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length() + 8);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' || c == '(' || c == ')') {
                sb.append('\\').append(c);
            } else if (c >= 32 && c <= 126) {
                sb.append(c);
            } else {
                sb.append(' ');
            }
        }
        return sb.toString();
    }

    private static void writeAscii(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.US_ASCII));
    }
}
