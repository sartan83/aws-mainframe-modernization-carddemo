package com.carddemo.loader;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Deterministic verification report returned by {@link CardDemoDataLoaderService}
 * containing exact per-table row counts, monetary totals, and SHA-256 checksums.
 */
public record DataLoadReport(
        DataFormat format,
        Map<String, Long> tableRowCounts,
        long skippedPlaceholderRecords,
        MonetaryTotals monetaryTotals,
        Map<String, String> tableChecksums,
        String overallChecksum
) {

    public DataLoadReport {
        Objects.requireNonNull(format, "format must not be null");
        Objects.requireNonNull(tableRowCounts, "tableRowCounts must not be null");
        Objects.requireNonNull(monetaryTotals, "monetaryTotals must not be null");
        Objects.requireNonNull(tableChecksums, "tableChecksums must not be null");
        Objects.requireNonNull(overallChecksum, "overallChecksum must not be null");
        tableRowCounts = Collections.unmodifiableMap(new LinkedHashMap<>(tableRowCounts));
        tableChecksums = Collections.unmodifiableMap(new LinkedHashMap<>(tableChecksums));
    }

    public long rowCount(String tableName) {
        return tableRowCounts.getOrDefault(tableName, 0L);
    }

    public long totalRows() {
        return tableRowCounts.values().stream().mapToLong(Long::longValue).sum();
    }

    public BigDecimal sumCurrBal() {
        return monetaryTotals.sumAccountCurrBal();
    }

    public BigDecimal sumTranAmt() {
        return monetaryTotals.sumTranAmt();
    }

    public record MonetaryTotals(
            BigDecimal sumAccountCurrBal,
            BigDecimal sumAccountCreditLimit,
            BigDecimal sumAccountCashCreditLimit,
            BigDecimal sumAccountCurrCycCredit,
            BigDecimal sumAccountCurrCycDebit,
            BigDecimal sumTcatBal,
            BigDecimal sumTranAmt,
            BigDecimal sumPendingAuthApprovedAmt,
            BigDecimal sumPendingAuthDeclinedAmt,
            BigDecimal sumPendingAuthDetailTranAmt,
            BigDecimal sumPendingAuthDetailApprovedAmt
    ) {
        public MonetaryTotals {
            Objects.requireNonNull(sumAccountCurrBal);
            Objects.requireNonNull(sumAccountCreditLimit);
            Objects.requireNonNull(sumAccountCashCreditLimit);
            Objects.requireNonNull(sumAccountCurrCycCredit);
            Objects.requireNonNull(sumAccountCurrCycDebit);
            Objects.requireNonNull(sumTcatBal);
            Objects.requireNonNull(sumTranAmt);
            Objects.requireNonNull(sumPendingAuthApprovedAmt);
            Objects.requireNonNull(sumPendingAuthDeclinedAmt);
            Objects.requireNonNull(sumPendingAuthDetailTranAmt);
            Objects.requireNonNull(sumPendingAuthDetailApprovedAmt);
        }
    }
}
