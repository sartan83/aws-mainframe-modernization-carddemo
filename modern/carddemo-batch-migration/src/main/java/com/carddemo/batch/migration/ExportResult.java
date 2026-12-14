package com.carddemo.batch.migration;

import java.nio.file.Path;

/** CBEXPORT 6000-FINALIZE statistics. */
public record ExportResult(
        Path exportFile,
        String exportTimestamp,
        long customersExported,
        long accountsExported,
        long xrefsExported,
        long transactionsExported,
        long cardsExported
) {
    public long totalExported() {
        return customersExported + accountsExported + xrefsExported + transactionsExported + cardsExported;
    }
}
