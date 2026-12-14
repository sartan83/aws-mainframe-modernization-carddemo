package com.carddemo.batch.statements;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.DisclosureGroupEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.DisclosureGroupRepository;
import com.carddemo.data.repository.TransactionCategoryBalanceRepository;
import com.carddemo.data.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Monthly interest calculation batch service ported from {@code CBACT04C.cbl} ({@code INTCALC.jcl}).
 *
 * <p>Reads {@code tcatbalf} in primary-key order ({@code acct_id}, {@code tran_type_cd}, {@code tran_cat_cd}),
 * resolves each account's interest rate from {@code discgrp} with fallback to {@code DEFAULT}, posts
 * interest {@code transact} records when the annual rate is non-zero, and updates {@code acctdat.curr_bal},
 * resetting {@code curr_cyc_credit} and {@code curr_cyc_debit} to {@code 0.00}.</p>
 */
@Service
public class InterestCalculationService {

    public static final String DEFAULT_DISCLOSURE_GROUP = "DEFAULT";
    public static final String INTEREST_TRAN_TYPE_CD = "01";
    public static final int INTEREST_TRAN_CAT_CD = 5;
    public static final String INTEREST_TRAN_SOURCE = "System";

    private static final BigDecimal TWELVE_HUNDRED = BigDecimal.valueOf(1200);
    private static final BigDecimal ZERO_AMOUNT = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final DateTimeFormatter DB2_TS_PREFIX = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH.mm.ss.SS");

    private final TransactionCategoryBalanceRepository categoryBalanceRepository;
    private final AccountRepository accountRepository;
    private final CardXrefRepository cardXrefRepository;
    private final DisclosureGroupRepository disclosureGroupRepository;
    private final TransactionRepository transactionRepository;
    private final CardDemoClock clock;

    public InterestCalculationService(
            TransactionCategoryBalanceRepository categoryBalanceRepository,
            AccountRepository accountRepository,
            CardXrefRepository cardXrefRepository,
            DisclosureGroupRepository disclosureGroupRepository,
            TransactionRepository transactionRepository,
            CardDemoClock clock
    ) {
        this.categoryBalanceRepository = Objects.requireNonNull(categoryBalanceRepository);
        this.accountRepository = Objects.requireNonNull(accountRepository);
        this.cardXrefRepository = Objects.requireNonNull(cardXrefRepository);
        this.disclosureGroupRepository = Objects.requireNonNull(disclosureGroupRepository);
        this.transactionRepository = Objects.requireNonNull(transactionRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public InterestCalculationResult calculateMonthlyInterest() {
        return calculateMonthlyInterest(null, null);
    }

    @Transactional
    public InterestCalculationResult calculateMonthlyInterest(String parmDate) {
        return calculateMonthlyInterest(parmDate, null);
    }

    @Transactional
    public InterestCalculationResult calculateMonthlyInterest(String parmDate, Path transactOutputPath) {
        String effectiveParmDate = normalizeParmDate(parmDate);
        List<TransactionCategoryBalanceEntity> balances =
                categoryBalanceRepository.findAllByOrderByAcctIdAscTranTypeCdAscTranCatCdAsc();

        int accountsUpdated = 0;
        long tranIdSuffix = 0L;
        BigDecimal grandTotalInterest = ZERO_AMOUNT;
        List<TransactionEntity> postedTransactions = new ArrayList<>();

        Long currentAcctId = null;
        AccountEntity currentAccount = null;
        CardXrefEntity currentXref = null;
        BigDecimal currentAccountInterest = ZERO_AMOUNT;

        for (TransactionCategoryBalanceEntity balance : balances) {
            Long acctId = balance.getAcctId();
            if (!acctId.equals(currentAcctId)) {
                if (currentAccount != null) {
                    updateAccount(currentAccount, currentAccountInterest);
                    accountsUpdated++;
                }
                currentAcctId = acctId;
                currentAccountInterest = ZERO_AMOUNT;
                currentAccount = accountRepository.findById(acctId)
                        .orElseThrow(() -> new IllegalStateException("Account not found for acct_id=" + acctId));
                currentXref = cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(acctId)
                        .orElseThrow(() -> new IllegalStateException("Card cross-reference not found for acct_id=" + acctId));
            }

            BigDecimal intRate = resolveInterestRate(
                    currentAccount.getGroupId(),
                    balance.getTranTypeCd(),
                    balance.getTranCatCd()
            );

            if (intRate.compareTo(BigDecimal.ZERO) != 0) {
                BigDecimal monthlyInterest = computeMonthlyInterest(balance.getTranCatBal(), intRate);
                currentAccountInterest = currentAccountInterest.add(monthlyInterest).setScale(2, RoundingMode.HALF_UP);
                grandTotalInterest = grandTotalInterest.add(monthlyInterest).setScale(2, RoundingMode.HALF_UP);

                tranIdSuffix++;
                TransactionEntity tx = buildInterestTransaction(
                        effectiveParmDate,
                        tranIdSuffix,
                        currentAccount.getAcctId(),
                        currentXref.getCardNum(),
                        monthlyInterest,
                        formatDb2Timestamp(clock.now())
                );
                postedTransactions.add(transactionRepository.save(tx));
            }
        }

        if (currentAccount != null) {
            updateAccount(currentAccount, currentAccountInterest);
            accountsUpdated++;
        }

        if (transactOutputPath != null) {
            writeSequentialTransactions(transactOutputPath, postedTransactions);
        }

        return new InterestCalculationResult(
                balances.size(),
                accountsUpdated,
                postedTransactions.size(),
                grandTotalInterest,
                postedTransactions
        );
    }

    /**
     * Computes monthly interest: {@code (tranCatBal * annualRate) / 1200} with scale 2 and {@link RoundingMode#HALF_UP}.
     */
    public static BigDecimal computeMonthlyInterest(BigDecimal tranCatBal, BigDecimal annualRate) {
        BigDecimal bal = tranCatBal == null ? ZERO_AMOUNT : tranCatBal;
        BigDecimal rate = annualRate == null ? ZERO_AMOUNT : annualRate;
        return bal.multiply(rate).divide(TWELVE_HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /**
     * Formats a timestamp in the 26-character DB2 format produced by {@code CBACT04C Z-GET-DB2-FORMAT-TIMESTAMP}:
     * {@code YYYY-MM-DD-HH.MM.SS.HH0000}.
     */
    public static String formatDb2Timestamp(LocalDateTime dateTime) {
        return dateTime.format(DB2_TS_PREFIX) + "0000";
    }

    private BigDecimal resolveInterestRate(String acctGroupId, String tranTypeCd, Integer tranCatCd) {
        String group = acctGroupId == null ? "" : acctGroupId;
        Optional<DisclosureGroupEntity> found = disclosureGroupRepository
                .findByAcctGroupIdAndTranTypeCdAndTranCatCd(group, tranTypeCd, tranCatCd);
        if (found.isEmpty()) {
            String trimmed = group.trim();
            if (!trimmed.equals(group)) {
                found = disclosureGroupRepository
                        .findByAcctGroupIdAndTranTypeCdAndTranCatCd(trimmed, tranTypeCd, tranCatCd);
            }
        }
        if (found.isEmpty()) {
            found = disclosureGroupRepository
                    .findByAcctGroupIdAndTranTypeCdAndTranCatCd(DEFAULT_DISCLOSURE_GROUP, tranTypeCd, tranCatCd);
        }
        DisclosureGroupEntity groupEntity = found.orElseThrow(() -> new IllegalStateException(
                "Disclosure group record missing for group=" + group
                        + " (and DEFAULT), type=" + tranTypeCd + ", cat=" + tranCatCd));
        return groupEntity.getIntRate() == null ? ZERO_AMOUNT : groupEntity.getIntRate();
    }

    private void updateAccount(AccountEntity account, BigDecimal totalInterest) {
        BigDecimal currentBalance = account.getCurrBal() == null ? ZERO_AMOUNT : account.getCurrBal();
        account.setCurrBal(currentBalance.add(totalInterest).setScale(2, RoundingMode.HALF_UP));
        account.setCurrCycCredit(ZERO_AMOUNT);
        account.setCurrCycDebit(ZERO_AMOUNT);
        accountRepository.save(account);
    }

    private TransactionEntity buildInterestTransaction(
            String parmDate,
            long suffix,
            Long acctId,
            String cardNum,
            BigDecimal monthlyInterest,
            String db2Timestamp
    ) {
        TransactionEntity tx = new TransactionEntity();
        tx.setTranId(parmDate + String.format("%06d", suffix));
        tx.setTranTypeCd(INTEREST_TRAN_TYPE_CD);
        tx.setTranCatCd(INTEREST_TRAN_CAT_CD);
        tx.setTranSource(INTEREST_TRAN_SOURCE);
        tx.setTranDesc("Int. for a/c " + String.format("%011d", acctId));
        tx.setTranAmt(monthlyInterest);
        tx.setTranMerchantId(0L);
        tx.setTranMerchantName("");
        tx.setTranMerchantCity("");
        tx.setTranMerchantZip("");
        tx.setTranCardNum(cardNum);
        tx.setTranOrigTs(db2Timestamp);
        tx.setTranProcTs(db2Timestamp);
        return tx;
    }

    private String normalizeParmDate(String parmDate) {
        String raw = (parmDate == null || parmDate.isBlank())
                ? clock.formattedDateYyyyMmDdCompact() + "00"
                : parmDate;
        if (raw.length() >= 10) {
            return raw.substring(0, 10);
        }
        return raw + " ".repeat(10 - raw.length());
    }

    private void writeSequentialTransactions(Path outputPath, List<TransactionEntity> transactions) {
        try {
            if (outputPath.getParent() != null) {
                Files.createDirectories(outputPath.getParent());
            }
            List<String> lines = new ArrayList<>(transactions.size());
            for (TransactionEntity tx : transactions) {
                lines.add(TransactionRecordCodec.formatAscii(tx));
            }
            Files.write(outputPath, lines, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed writing interest transactions to " + outputPath, ex);
        }
    }
}
