package com.carddemo.batch.migration;

import java.nio.file.Path;
import java.util.List;

/** CBIMPORT 4000-FINALIZE statistics plus the records written to the error file. */
public record ImportResult(
        Path importFile,
        Path errorFile,
        long totalRecordsRead,
        long customersImported,
        long accountsImported,
        long xrefsImported,
        long transactionsImported,
        long cardsImported,
        long unknownRecordTypes,
        long lowValueFieldsNormalized,
        List<ImportRejection> rejections
) {
    public ImportResult {
        rejections = List.copyOf(rejections);
    }

    public long errorsWritten() {
        return rejections.size();
    }

    public long totalImported() {
        return customersImported + accountsImported + xrefsImported + transactionsImported + cardsImported;
    }
}
