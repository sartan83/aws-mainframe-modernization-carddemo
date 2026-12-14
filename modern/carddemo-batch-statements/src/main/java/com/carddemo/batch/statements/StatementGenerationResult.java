package com.carddemo.batch.statements;

import java.nio.file.Path;
import java.util.List;

/**
 * Execution summary for {@link StatementGenerationService}
 * ({@code CBSTM03A.CBL} + {@code CBSTM03B.CBL} / {@code CREASTMT.JCL} + {@code TXT2PDF1.JCL}).
 */
public record StatementGenerationResult(
        int cardsProcessed,
        int transactionsPrinted,
        List<String> textLines,
        List<String> htmlLines,
        byte[] pdfBytes,
        Path textOutputPath,
        Path htmlOutputPath,
        Path pdfOutputPath
) {
    public StatementGenerationResult {
        textLines = List.copyOf(textLines);
        htmlLines = List.copyOf(htmlLines);
        pdfBytes = pdfBytes == null ? null : pdfBytes.clone();
    }

    public String textContent() {
        return String.join(System.lineSeparator(), textLines)
                + (textLines.isEmpty() ? "" : System.lineSeparator());
    }

    public String htmlContent() {
        return String.join(System.lineSeparator(), htmlLines)
                + (htmlLines.isEmpty() ? "" : System.lineSeparator());
    }
}
