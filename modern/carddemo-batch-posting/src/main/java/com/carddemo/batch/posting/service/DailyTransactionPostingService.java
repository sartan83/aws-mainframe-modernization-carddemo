package com.carddemo.batch.posting.service;

import com.carddemo.batch.posting.io.FixedWidthRecordIo;
import com.carddemo.batch.posting.model.PostTranResult;
import com.carddemo.batch.posting.model.RejectReason;
import com.carddemo.batch.posting.model.RejectedTransaction;
import com.carddemo.common.CardDemoClock;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.TransactionCategoryBalanceRecordCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceId;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.TransactionCategoryBalanceRepository;
import com.carddemo.data.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Migration of {@code CBTRN02C.cbl} ({@code POSTTRAN.jcl}):
 * validates daily transactions against {@code cardxref} and {@code acctdat},
 * writes invalid records with exact COBOL reject codes to {@code DALYREJS},
 * updates {@code acctdat}, upserts {@code tcatbalf}, and inserts posted records into {@code transact}.
 */
@Service
public class DailyTransactionPostingService {

    private final CardXrefRepository cardXrefRepository;
    private final AccountRepository accountRepository;
    private final TransactionCategoryBalanceRepository tcatbalRepository;
    private final TransactionRepository transactionRepository;
    private final CardDemoClock clock;

    public DailyTransactionPostingService(
            CardXrefRepository cardXrefRepository,
            AccountRepository accountRepository,
            TransactionCategoryBalanceRepository tcatbalRepository,
            TransactionRepository transactionRepository,
            CardDemoClock clock) {
        this.cardXrefRepository = Objects.requireNonNull(cardXrefRepository, "cardXrefRepository must not be null");
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository must not be null");
        this.tcatbalRepository = Objects.requireNonNull(tcatbalRepository, "tcatbalRepository must not be null");
        this.transactionRepository = Objects.requireNonNull(transactionRepository, "transactionRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Posts daily transactions from a fixed-width or line-sequential {@code DALYTRAN} file into PostgreSQL.
     */
    @Transactional
    public PostTranResult postDailyTransactions(Path dailyTranFile, Path rejectsOutputFile) throws IOException {
        Objects.requireNonNull(dailyTranFile, "dailyTranFile must not be null");
        List<RawDailyTransaction> inputs = readDailyTransactions(dailyTranFile);
        return executePosting(inputs, new JpaPostingStore(), rejectsOutputFile, clock);
    }

    /**
     * Posts in-memory daily transactions into PostgreSQL.
     */
    @Transactional
    public PostTranResult postDailyTransactions(
            List<TransactionEntity> dailyTransactions, Path rejectsOutputFile) throws IOException {
        Objects.requireNonNull(dailyTransactions, "dailyTransactions must not be null");
        List<RawDailyTransaction> inputs = new ArrayList<>(dailyTransactions.size());
        for (TransactionEntity entity : dailyTransactions) {
            inputs.add(new RawDailyTransaction(entity, TransactionRecordCodec.formatAscii(entity)));
        }
        return executePosting(inputs, new JpaPostingStore(), rejectsOutputFile, clock);
    }

    /**
     * File-mode execution of {@code CBTRN02C} for direct GnuCOBOL golden-master parity against {@code tools/golden/}.
     * Does not require a database connection.
     */
    public static PostTranResult postDailyTransactionsFileMode(
            Path dailyTranFile,
            Path xrefFile,
            Path acctFile,
            Path tcatbalFile,
            Path tranOutputFile,
            Path rejectsOutputFile,
            Path acctOutputFile,
            Path tcatbalOutputFile,
            CardDemoClock clock) throws IOException {
        Objects.requireNonNull(dailyTranFile, "dailyTranFile must not be null");
        Objects.requireNonNull(xrefFile, "xrefFile must not be null");
        Objects.requireNonNull(acctFile, "acctFile must not be null");
        Objects.requireNonNull(tcatbalFile, "tcatbalFile must not be null");
        Objects.requireNonNull(clock, "clock must not be null");

        InMemoryPostingStore store = InMemoryPostingStore.loadFromFiles(xrefFile, acctFile, tcatbalFile);
        List<RawDailyTransaction> inputs = readDailyTransactions(dailyTranFile);
        PostTranResult result = executePosting(inputs, store, rejectsOutputFile, clock);

        if (tranOutputFile != null) {
            List<String> tranLines = store.postedTransactions().stream()
                    .map(TransactionRecordCodec::formatAscii)
                    .toList();
            FixedWidthRecordIo.writeLineSequential(tranOutputFile, tranLines, TransactionRecordCodec.RECORD_LENGTH);
        }
        if (acctOutputFile != null) {
            List<String> acctLines = store.accounts().stream()
                    .map(AccountRecordCodec::formatAscii)
                    .toList();
            FixedWidthRecordIo.writeLineSequential(acctOutputFile, acctLines, AccountRecordCodec.RECORD_LENGTH);
        }
        if (tcatbalOutputFile != null) {
            List<String> tcatLines = store.categoryBalances().stream()
                    .map(TransactionCategoryBalanceRecordCodec::formatAscii)
                    .toList();
            FixedWidthRecordIo.writeLineSequential(
                    tcatbalOutputFile, tcatLines, TransactionCategoryBalanceRecordCodec.RECORD_LENGTH);
        }
        return result;
    }

    private static List<RawDailyTransaction> readDailyTransactions(Path dailyTranFile) throws IOException {
        List<String> rawLines = FixedWidthRecordIo.readRecords(dailyTranFile, TransactionRecordCodec.RECORD_LENGTH);
        List<RawDailyTransaction> inputs = new ArrayList<>(rawLines.size());
        for (String raw : rawLines) {
            Optional<TransactionEntity> parsed = TransactionRecordCodec.parseAsciiOrEmpty(raw);
            if (parsed.isPresent()) {
                inputs.add(new RawDailyTransaction(parsed.get(), raw));
            }
        }
        return inputs;
    }

    private static PostTranResult executePosting(
            List<RawDailyTransaction> inputs,
            PostingStore store,
            Path rejectsOutputFile,
            CardDemoClock clock) throws IOException {
        int processedCount = 0;
        int postedCount = 0;
        List<RejectedTransaction> rejects = new ArrayList<>();

        for (RawDailyTransaction input : inputs) {
            processedCount++;
            TransactionEntity daly = input.entity();
            ValidationOutcome outcome = validateTransaction(daly, store);
            if (outcome.rejectReason() == null) {
                postTransaction(daly, outcome.xref(), outcome.account(), store, clock);
                postedCount++;
            } else {
                rejects.add(new RejectedTransaction(
                        daly,
                        input.rawRecord(),
                        outcome.rejectReason().code(),
                        outcome.rejectReason().description()));
            }
        }

        if (rejectsOutputFile != null) {
            List<String> rejectLines = rejects.stream()
                    .map(RejectedTransaction::formatAscii)
                    .toList();
            FixedWidthRecordIo.writeFixedSequential(
                    rejectsOutputFile, rejectLines, RejectedTransaction.RECORD_LENGTH);
        }

        int rejectedCount = rejects.size();
        int returnCode = rejectedCount > 0 ? 4 : 0;
        return new PostTranResult(processedCount, postedCount, rejectedCount, returnCode, rejects);
    }

    /**
     * Exact port of {@code 1500-VALIDATE-TRAN}, {@code 1500-A-LOOKUP-XREF}, and {@code 1500-B-LOOKUP-ACCT}.
     * Note: checks 102 (overlimit) and 103 (expiration) run sequentially so 103 overwrites 102 if both fail,
     * matching {@code CBTRN02C.cbl} lines 407-420.
     */
    private static ValidationOutcome validateTransaction(TransactionEntity daly, PostingStore store) {
        Optional<CardXrefEntity> xrefOpt = store.findXref(daly.getTranCardNum());
        if (xrefOpt.isEmpty()) {
            return new ValidationOutcome(null, null, RejectReason.INVALID_CARD_NUMBER);
        }

        CardXrefEntity xref = xrefOpt.get();
        Optional<AccountEntity> acctOpt = store.findAccount(xref.getAcctId());
        if (acctOpt.isEmpty()) {
            return new ValidationOutcome(xref, null, RejectReason.ACCOUNT_NOT_FOUND);
        }

        AccountEntity acct = acctOpt.get();
        RejectReason failReason = null;

        BigDecimal tempBal = nonNull(acct.getCurrCycCredit())
                .subtract(nonNull(acct.getCurrCycDebit()))
                .add(nonNull(daly.getTranAmt()));

        if (nonNull(acct.getCreditLimit()).compareTo(tempBal) < 0) {
            failReason = RejectReason.OVERLIMIT_TRANSACTION;
        }

        String origDate = extractDatePrefix(daly.getTranOrigTs());
        String expirationDate = acct.getExpirationDate() == null ? "" : acct.getExpirationDate();
        if (expirationDate.compareTo(origDate) < 0) {
            failReason = RejectReason.AFTER_ACCOUNT_EXPIRATION;
        }

        return new ValidationOutcome(xref, acct, failReason);
    }

    /**
     * Exact port of {@code 2000-POST-TRANSACTION}, {@code 2700-UPDATE-TCATBAL},
     * {@code 2800-UPDATE-ACCOUNT-REC}, and {@code 2900-WRITE-TRANSACTION-FILE}.
     */
    private static void postTransaction(
            TransactionEntity daly,
            CardXrefEntity xref,
            AccountEntity acct,
            PostingStore store,
            CardDemoClock clock) {
        TransactionEntity posted = new TransactionEntity();
        posted.setTranId(daly.getTranId());
        posted.setTranTypeCd(daly.getTranTypeCd());
        posted.setTranCatCd(daly.getTranCatCd());
        posted.setTranSource(daly.getTranSource());
        posted.setTranDesc(daly.getTranDesc());
        posted.setTranAmt(nonNull(daly.getTranAmt()));
        posted.setTranMerchantId(daly.getTranMerchantId());
        posted.setTranMerchantName(daly.getTranMerchantName());
        posted.setTranMerchantCity(daly.getTranMerchantCity());
        posted.setTranMerchantZip(daly.getTranMerchantZip());
        posted.setTranCardNum(daly.getTranCardNum());
        posted.setTranOrigTs(daly.getTranOrigTs());
        posted.setTranProcTs(FixedWidthRecordIo.formatDb2Timestamp(clock.now()));

        // 2700-UPDATE-TCATBAL
        TransactionCategoryBalanceId tcatId = new TransactionCategoryBalanceId(
                xref.getAcctId(), daly.getTranTypeCd(), daly.getTranCatCd());
        Optional<TransactionCategoryBalanceEntity> existingBal = store.findCategoryBalance(tcatId);
        if (existingBal.isPresent()) {
            TransactionCategoryBalanceEntity bal = existingBal.get();
            bal.setTranCatBal(nonNull(bal.getTranCatBal()).add(posted.getTranAmt()));
            store.saveCategoryBalance(bal);
        } else {
            TransactionCategoryBalanceEntity created = new TransactionCategoryBalanceEntity(
                    xref.getAcctId(), daly.getTranTypeCd(), daly.getTranCatCd(), posted.getTranAmt());
            store.saveCategoryBalance(created);
        }

        // 2800-UPDATE-ACCOUNT-REC
        acct.setCurrBal(nonNull(acct.getCurrBal()).add(posted.getTranAmt()));
        if (posted.getTranAmt().compareTo(BigDecimal.ZERO) >= 0) {
            acct.setCurrCycCredit(nonNull(acct.getCurrCycCredit()).add(posted.getTranAmt()));
        } else {
            acct.setCurrCycDebit(nonNull(acct.getCurrCycDebit()).add(posted.getTranAmt()));
        }
        store.saveAccount(acct);

        // 2900-WRITE-TRANSACTION-FILE
        store.saveTransaction(posted);
    }

    private static String extractDatePrefix(String timestamp) {
        if (timestamp == null) {
            return "";
        }
        return timestamp.length() >= 10 ? timestamp.substring(0, 10) : timestamp;
    }

    private static BigDecimal nonNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private record RawDailyTransaction(TransactionEntity entity, String rawRecord) {
    }

    private record ValidationOutcome(CardXrefEntity xref, AccountEntity account, RejectReason rejectReason) {
    }

    private interface PostingStore {
        Optional<CardXrefEntity> findXref(String cardNum);

        Optional<AccountEntity> findAccount(Long acctId);

        void saveAccount(AccountEntity account);

        Optional<TransactionCategoryBalanceEntity> findCategoryBalance(TransactionCategoryBalanceId id);

        void saveCategoryBalance(TransactionCategoryBalanceEntity balance);

        void saveTransaction(TransactionEntity transaction);
    }

    private final class JpaPostingStore implements PostingStore {
        @Override
        public Optional<CardXrefEntity> findXref(String cardNum) {
            return cardXrefRepository.findById(cardNum);
        }

        @Override
        public Optional<AccountEntity> findAccount(Long acctId) {
            return accountRepository.findById(acctId);
        }

        @Override
        public void saveAccount(AccountEntity account) {
            accountRepository.save(account);
        }

        @Override
        public Optional<TransactionCategoryBalanceEntity> findCategoryBalance(TransactionCategoryBalanceId id) {
            return tcatbalRepository.findById(id);
        }

        @Override
        public void saveCategoryBalance(TransactionCategoryBalanceEntity balance) {
            tcatbalRepository.save(balance);
        }

        @Override
        public void saveTransaction(TransactionEntity transaction) {
            transactionRepository.save(transaction);
        }
    }

    private static final class InMemoryPostingStore implements PostingStore {
        private static final Comparator<TransactionCategoryBalanceId> TCAT_KEY_ORDER = Comparator
                .comparing((TransactionCategoryBalanceId id) -> EbcdicCodec.padLeftZero(id.getAcctId(), 11))
                .thenComparing(id -> EbcdicCodec.padRight(id.getTranTypeCd(), 2))
                .thenComparing(id -> EbcdicCodec.padLeftZero(id.getTranCatCd(), 4));

        private final Map<String, CardXrefEntity> xrefs = new TreeMap<>();
        private final Map<Long, AccountEntity> accounts = new TreeMap<>();
        private final Map<TransactionCategoryBalanceId, TransactionCategoryBalanceEntity> balances =
                new TreeMap<>(TCAT_KEY_ORDER);
        private final Map<String, TransactionEntity> transactions = new TreeMap<>();

        static InMemoryPostingStore loadFromFiles(Path xrefFile, Path acctFile, Path tcatbalFile) throws IOException {
            InMemoryPostingStore store = new InMemoryPostingStore();
            for (String line : FixedWidthRecordIo.readRecords(xrefFile, CardXrefRecordCodec.RECORD_LENGTH)) {
                CardXrefEntity xref = CardXrefRecordCodec.parseAscii(line);
                store.xrefs.put(xref.getCardNum(), xref);
            }
            for (String line : FixedWidthRecordIo.readRecords(acctFile, AccountRecordCodec.RECORD_LENGTH)) {
                AccountEntity acct = AccountRecordCodec.parseAscii(line);
                store.accounts.put(acct.getAcctId(), acct);
            }
            for (String line : FixedWidthRecordIo.readRecords(
                    tcatbalFile, TransactionCategoryBalanceRecordCodec.RECORD_LENGTH)) {
                TransactionCategoryBalanceEntity bal = TransactionCategoryBalanceRecordCodec.parseAscii(line);
                TransactionCategoryBalanceId id = new TransactionCategoryBalanceId(
                        bal.getAcctId(), bal.getTranTypeCd(), bal.getTranCatCd());
                store.balances.put(id, bal);
            }
            return store;
        }

        @Override
        public Optional<CardXrefEntity> findXref(String cardNum) {
            return Optional.ofNullable(xrefs.get(cardNum));
        }

        @Override
        public Optional<AccountEntity> findAccount(Long acctId) {
            return Optional.ofNullable(accounts.get(acctId));
        }

        @Override
        public void saveAccount(AccountEntity account) {
            accounts.put(account.getAcctId(), account);
        }

        @Override
        public Optional<TransactionCategoryBalanceEntity> findCategoryBalance(TransactionCategoryBalanceId id) {
            return Optional.ofNullable(balances.get(id));
        }

        @Override
        public void saveCategoryBalance(TransactionCategoryBalanceEntity balance) {
            TransactionCategoryBalanceId id = new TransactionCategoryBalanceId(
                    balance.getAcctId(), balance.getTranTypeCd(), balance.getTranCatCd());
            balances.put(id, balance);
        }

        @Override
        public void saveTransaction(TransactionEntity transaction) {
            transactions.put(transaction.getTranId(), transaction);
        }

        List<TransactionEntity> postedTransactions() {
            return new ArrayList<>(transactions.values());
        }

        List<AccountEntity> accounts() {
            return new ArrayList<>(accounts.values());
        }

        List<TransactionCategoryBalanceEntity> categoryBalances() {
            return new ArrayList<>(balances.values());
        }
    }
}
