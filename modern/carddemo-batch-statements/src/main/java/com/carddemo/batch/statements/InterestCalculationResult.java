package com.carddemo.batch.statements;

import com.carddemo.data.entity.TransactionEntity;

import java.math.BigDecimal;
import java.util.List;

/**
 * Execution summary for {@link InterestCalculationService} ({@code CBACT04C.cbl} / {@code INTCALC.jcl}).
 */
public record InterestCalculationResult(
        int categoryBalancesRead,
        int accountsUpdated,
        int transactionsPosted,
        BigDecimal totalInterestPosted,
        List<TransactionEntity> postedTransactions
) {
    public InterestCalculationResult {
        postedTransactions = List.copyOf(postedTransactions);
    }
}
