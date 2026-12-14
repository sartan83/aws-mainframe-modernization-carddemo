package com.carddemo.loader;

import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.CardRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.CustomerRecordCodec;
import com.carddemo.data.codec.DisclosureGroupRecordCodec;
import com.carddemo.data.codec.ImsPendingAuthUnloadCodec;
import com.carddemo.data.codec.TransactionCategoryBalanceRecordCodec;
import com.carddemo.data.codec.TransactionCategoryRecordCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.codec.TransactionTypeRecordCodec;
import com.carddemo.data.codec.UserSecurityRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.DisclosureGroupEntity;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.entity.TransactionTypeEntity;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.AuthFraudReportRepository;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.DisclosureGroupRepository;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import com.carddemo.data.repository.TransactionCategoryBalanceRepository;
import com.carddemo.data.repository.TransactionCategoryRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.data.repository.TransactionTypeRepository;
import com.carddemo.data.repository.UserSecurityRepository;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Deterministic EBCDIC/ASCII/IMS/DB2 data loader for CardDemo PostgreSQL tables.
 *
 * <p>Loads all 12 CardDemo sample tables in FK-safe order:
 * {@code usrsec}, {@code trantype}, {@code trancatg}, {@code discgrp}, {@code custdat},
 * {@code acctdat}, {@code carddat}, {@code cardxref}, {@code tcatbalf}, {@code transact},
 * {@code pending_auth_summary}, {@code pending_auth_detail}.
 */
@Service
public class CardDemoDataLoaderService {

    public static final String TABLE_USRSEC = "usrsec";
    public static final String TABLE_TRANTYPE = "trantype";
    public static final String TABLE_TRANCATG = "trancatg";
    public static final String TABLE_DISCGRP = "discgrp";
    public static final String TABLE_CUSTDAT = "custdat";
    public static final String TABLE_ACCTDAT = "acctdat";
    public static final String TABLE_CARDDAT = "carddat";
    public static final String TABLE_CARDXREF = "cardxref";
    public static final String TABLE_TCATBALF = "tcatbalf";
    public static final String TABLE_TRANSACT = "transact";
    public static final String TABLE_PENDING_AUTH_SUMMARY = "pending_auth_summary";
    public static final String TABLE_PENDING_AUTH_DETAIL = "pending_auth_detail";

    public static final List<String> LOAD_ORDER = List.of(
            TABLE_USRSEC,
            TABLE_TRANTYPE,
            TABLE_TRANCATG,
            TABLE_DISCGRP,
            TABLE_CUSTDAT,
            TABLE_ACCTDAT,
            TABLE_CARDDAT,
            TABLE_CARDXREF,
            TABLE_TCATBALF,
            TABLE_TRANSACT,
            TABLE_PENDING_AUTH_SUMMARY,
            TABLE_PENDING_AUTH_DETAIL
    );

    private static final String ASCII_DIR = "app/data/ASCII";
    private static final String EBCDIC_DIR = "app/data/EBCDIC";
    private static final String IMS_UNLOAD_REL_PATH =
            "app/app-authorization-ims-db2-mq/data/EBCDIC/AWS.M2.CARDDEMO.IMSDATA.DBPAUTP0.dat";
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);

    private final UserSecurityRepository userSecurityRepository;
    private final TransactionTypeRepository transactionTypeRepository;
    private final TransactionCategoryRepository transactionCategoryRepository;
    private final DisclosureGroupRepository disclosureGroupRepository;
    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final CardRepository cardRepository;
    private final CardXrefRepository cardXrefRepository;
    private final TransactionCategoryBalanceRepository transactionCategoryBalanceRepository;
    private final TransactionRepository transactionRepository;
    private final PendingAuthSummaryRepository pendingAuthSummaryRepository;
    private final PendingAuthDetailRepository pendingAuthDetailRepository;
    private final AuthFraudReportRepository authFraudReportRepository;
    private final EntityManager entityManager;

    public record TransactionLoadResult(int loadedCount, int skippedPlaceholderCount) {
    }

    public CardDemoDataLoaderService(
            UserSecurityRepository userSecurityRepository,
            TransactionTypeRepository transactionTypeRepository,
            TransactionCategoryRepository transactionCategoryRepository,
            DisclosureGroupRepository disclosureGroupRepository,
            CustomerRepository customerRepository,
            AccountRepository accountRepository,
            CardRepository cardRepository,
            CardXrefRepository cardXrefRepository,
            TransactionCategoryBalanceRepository transactionCategoryBalanceRepository,
            TransactionRepository transactionRepository,
            PendingAuthSummaryRepository pendingAuthSummaryRepository,
            PendingAuthDetailRepository pendingAuthDetailRepository,
            AuthFraudReportRepository authFraudReportRepository,
            EntityManager entityManager) {
        this.userSecurityRepository = userSecurityRepository;
        this.transactionTypeRepository = transactionTypeRepository;
        this.transactionCategoryRepository = transactionCategoryRepository;
        this.disclosureGroupRepository = disclosureGroupRepository;
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.cardRepository = cardRepository;
        this.cardXrefRepository = cardXrefRepository;
        this.transactionCategoryBalanceRepository = transactionCategoryBalanceRepository;
        this.transactionRepository = transactionRepository;
        this.pendingAuthSummaryRepository = pendingAuthSummaryRepository;
        this.pendingAuthDetailRepository = pendingAuthDetailRepository;
        this.authFraudReportRepository = authFraudReportRepository;
        this.entityManager = entityManager;
    }

    /**
     * Walks up from the current working directory to locate the repository root
     * containing {@code app/data/ASCII} and {@code app/data/EBCDIC}.
     */
    public static Path locateRepoRoot() {
        Path p = Path.of("").toAbsolutePath().normalize();
        while (p != null) {
            if (Files.isDirectory(p.resolve(ASCII_DIR)) && Files.isDirectory(p.resolve(EBCDIC_DIR))) {
                return p;
            }
            p = p.getParent();
        }
        throw new IllegalStateException("Could not locate CardDemo repository root containing " + ASCII_DIR);
    }

    /**
     * Deletes all rows from all 13 CardDemo tables in reverse FK-safe order.
     */
    @Transactional
    public void cleanAll() {
        authFraudReportRepository.deleteAllInBatch();
        pendingAuthDetailRepository.deleteAllInBatch();
        pendingAuthSummaryRepository.deleteAllInBatch();
        transactionRepository.deleteAllInBatch();
        transactionCategoryBalanceRepository.deleteAllInBatch();
        cardXrefRepository.deleteAllInBatch();
        cardRepository.deleteAllInBatch();
        accountRepository.deleteAllInBatch();
        customerRepository.deleteAllInBatch();
        disclosureGroupRepository.deleteAllInBatch();
        transactionCategoryRepository.deleteAllInBatch();
        transactionTypeRepository.deleteAllInBatch();
        userSecurityRepository.deleteAllInBatch();
        entityManager.flush();
        entityManager.clear();
    }

    /**
     * Cleans all CardDemo tables and loads the full sample dataset in FK-safe order.
     */
    @Transactional
    public DataLoadReport cleanAndLoad(Path repoRoot, DataFormat format) {
        cleanAll();
        return loadAll(repoRoot, format);
    }

    /**
     * Loads all CardDemo sample datasets in FK-safe order (idempotent via JPA merge/upsert)
     * and returns a deterministic {@link DataLoadReport} verified against PostgreSQL.
     */
    @Transactional
    public DataLoadReport loadAll(Path repoRoot, DataFormat format) {
        Objects.requireNonNull(repoRoot, "repoRoot must not be null");
        Objects.requireNonNull(format, "format must not be null");

        Path root = repoRoot.toAbsolutePath().normalize();
        Path asciiDir = root.resolve(ASCII_DIR);
        Path ebcdicDir = root.resolve(EBCDIC_DIR);

        // 1. usrsec (ASCII sample dir has no usrsec.txt by default; fall back to EBCDIC USRSEC.PS)
        List<UserSecurityEntity> users = loadUsers(asciiDir, ebcdicDir, format);
        userSecurityRepository.saveAll(users);
        userSecurityRepository.flush();

        // 2. trantype (DB2 TRNTYPE.ddl / CVTRA03Y)
        List<TransactionTypeEntity> tranTypes = loadFixedRecords(
                asciiDir.resolve("trantype.txt"),
                ebcdicDir.resolve("AWS.M2.CARDDEMO.TRANTYPE.PS"),
                format,
                TransactionTypeRecordCodec.RECORD_LENGTH,
                TransactionTypeRecordCodec::parseAscii,
                TransactionTypeRecordCodec::parseEbcdic);
        transactionTypeRepository.saveAll(tranTypes);
        transactionTypeRepository.flush();

        // 3. trancatg (DB2 TRNTYCAT.ddl / CVTRA04Y; FK -> trantype)
        List<TransactionCategoryEntity> tranCategories = loadFixedRecords(
                asciiDir.resolve("trancatg.txt"),
                ebcdicDir.resolve("AWS.M2.CARDDEMO.TRANCATG.PS"),
                format,
                TransactionCategoryRecordCodec.RECORD_LENGTH,
                TransactionCategoryRecordCodec::parseAscii,
                TransactionCategoryRecordCodec::parseEbcdic);
        transactionCategoryRepository.saveAll(tranCategories);
        transactionCategoryRepository.flush();

        // 4. discgrp (CVTRA02Y)
        List<DisclosureGroupEntity> discGroups = loadFixedRecords(
                asciiDir.resolve("discgrp.txt"),
                ebcdicDir.resolve("AWS.M2.CARDDEMO.DISCGRP.PS"),
                format,
                DisclosureGroupRecordCodec.RECORD_LENGTH,
                DisclosureGroupRecordCodec::parseAscii,
                DisclosureGroupRecordCodec::parseEbcdic);
        disclosureGroupRepository.saveAll(discGroups);
        disclosureGroupRepository.flush();

        // 5. custdat (CVCUS01Y)
        List<CustomerEntity> customers = loadFixedRecords(
                asciiDir.resolve("custdata.txt"),
                ebcdicDir.resolve("AWS.M2.CARDDEMO.CUSTDATA.PS"),
                format,
                CustomerRecordCodec.RECORD_LENGTH,
                CustomerRecordCodec::parseAscii,
                CustomerRecordCodec::parseEbcdic);
        customerRepository.saveAll(customers);
        customerRepository.flush();

        // 6. acctdat (CVACT01Y)
        List<AccountEntity> accounts = loadFixedRecords(
                asciiDir.resolve("acctdata.txt"),
                ebcdicDir.resolve("AWS.M2.CARDDEMO.ACCTDATA.PS"),
                format,
                AccountRecordCodec.RECORD_LENGTH,
                AccountRecordCodec::parseAscii,
                AccountRecordCodec::parseEbcdic);
        accountRepository.saveAll(accounts);
        accountRepository.flush();

        // 7. carddat (CVACT02Y; FK -> acctdat)
        List<CardEntity> cards = loadFixedRecords(
                asciiDir.resolve("carddata.txt"),
                ebcdicDir.resolve("AWS.M2.CARDDEMO.CARDDATA.PS"),
                format,
                CardRecordCodec.RECORD_LENGTH,
                CardRecordCodec::parseAscii,
                CardRecordCodec::parseEbcdic);
        cardRepository.saveAll(cards);
        cardRepository.flush();

        // 8. cardxref (CVACT03Y; FK -> custdat, acctdat)
        List<CardXrefEntity> xrefs = loadFixedRecords(
                asciiDir.resolve("cardxref.txt"),
                ebcdicDir.resolve("AWS.M2.CARDDEMO.CARDXREF.PS"),
                format,
                CardXrefRecordCodec.RECORD_LENGTH,
                CardXrefRecordCodec::parseAscii,
                CardXrefRecordCodec::parseEbcdic);
        cardXrefRepository.saveAll(xrefs);
        cardXrefRepository.flush();

        // 9. tcatbalf (CVTRA01Y)
        List<TransactionCategoryBalanceEntity> tcatBalances = loadFixedRecords(
                asciiDir.resolve("tcatbal.txt"),
                ebcdicDir.resolve("AWS.M2.CARDDEMO.TCATBALF.PS"),
                format,
                TransactionCategoryBalanceRecordCodec.RECORD_LENGTH,
                TransactionCategoryBalanceRecordCodec::parseAscii,
                TransactionCategoryBalanceRecordCodec::parseEbcdic);
        transactionCategoryBalanceRepository.saveAll(tcatBalances);
        transactionCategoryBalanceRepository.flush();

        // 10. transact (CVTRA05Y/06Y; skips LOW-VALUES placeholders such as DALYTRAN.PS.INIT)
        long skippedPlaceholders = loadTransactions(asciiDir, ebcdicDir, format);

        // 11 & 12. pending_auth_summary & pending_auth_detail (IMS DBPAUTP0 HD unload; FK detail -> summary)
        Path imsUnloadFile = root.resolve(IMS_UNLOAD_REL_PATH);
        if (Files.isRegularFile(imsUnloadFile)) {
            byte[] imsBytes = readBytes(imsUnloadFile);
            ImsPendingAuthUnloadCodec.UnloadDataset unload = ImsPendingAuthUnloadCodec.parseUnloadFile(imsBytes);
            pendingAuthSummaryRepository.saveAll(unload.summaries());
            pendingAuthSummaryRepository.flush();
            pendingAuthDetailRepository.saveAll(unload.details());
            pendingAuthDetailRepository.flush();
        }

        entityManager.flush();
        entityManager.clear();

        return verifyDatabase(format, skippedPlaceholders);
    }

    /**
     * Parses and persists a single transaction file in ASCII or EBCDIC format,
     * cleanly skipping LOW-VALUES placeholder records (such as {@code DALYTRAN.PS.INIT}).
     */
    @Transactional
    public TransactionLoadResult loadTransactionsFromFile(Path file, DataFormat format) {
        Objects.requireNonNull(file, "file must not be null");
        Objects.requireNonNull(format, "format must not be null");

        List<TransactionEntity> entities = new ArrayList<>();
        int skipped = 0;

        if (format == DataFormat.ASCII) {
            for (String line : readLines(file)) {
                if (line.isEmpty()) {
                    continue;
                }
                Optional<TransactionEntity> parsed = TransactionRecordCodec.parseAsciiOrEmpty(line);
                if (parsed.isPresent()) {
                    entities.add(parsed.get());
                } else {
                    skipped++;
                }
            }
        } else {
            byte[] bytes = readBytes(file);
            validateFixedLength(file, bytes.length, TransactionRecordCodec.RECORD_LENGTH);
            for (int offset = 0; offset < bytes.length; offset += TransactionRecordCodec.RECORD_LENGTH) {
                Optional<TransactionEntity> parsed = TransactionRecordCodec.parseEbcdicOrEmpty(bytes, offset);
                if (parsed.isPresent()) {
                    entities.add(parsed.get());
                } else {
                    skipped++;
                }
            }
        }

        if (!entities.isEmpty()) {
            transactionRepository.saveAll(entities);
            transactionRepository.flush();
        }
        return new TransactionLoadResult(entities.size(), skipped);
    }

    /**
     * Queries all 12 loaded tables from PostgreSQL and builds a deterministic {@link DataLoadReport}
     * with exact row counts, monetary totals, per-table SHA-256 checksums, and an overall SHA-256 checksum.
     */
    @Transactional(readOnly = true)
    public DataLoadReport verifyDatabase(DataFormat format, long skippedPlaceholderRecords) {
        List<UserSecurityEntity> users = userSecurityRepository.findAll().stream()
                .sorted(Comparator.comparing(UserSecurityEntity::getUserId))
                .toList();
        List<TransactionTypeEntity> tranTypes = transactionTypeRepository.findAll().stream()
                .sorted(Comparator.comparing(TransactionTypeEntity::getTranType))
                .toList();
        List<TransactionCategoryEntity> tranCats = transactionCategoryRepository.findAll().stream()
                .sorted(Comparator.comparing(TransactionCategoryEntity::getTranType)
                        .thenComparing(TransactionCategoryEntity::getTranCatCd))
                .toList();
        List<DisclosureGroupEntity> discGroups = disclosureGroupRepository.findAll().stream()
                .sorted(Comparator.comparing(DisclosureGroupEntity::getAcctGroupId)
                        .thenComparing(DisclosureGroupEntity::getTranTypeCd)
                        .thenComparing(DisclosureGroupEntity::getTranCatCd))
                .toList();
        List<CustomerEntity> customers = customerRepository.findAll().stream()
                .sorted(Comparator.comparing(CustomerEntity::getCustId))
                .toList();
        List<AccountEntity> accounts = accountRepository.findAll().stream()
                .sorted(Comparator.comparing(AccountEntity::getAcctId))
                .toList();
        List<CardEntity> cards = cardRepository.findAll().stream()
                .sorted(Comparator.comparing(CardEntity::getCardNum))
                .toList();
        List<CardXrefEntity> xrefs = cardXrefRepository.findAll().stream()
                .sorted(Comparator.comparing(CardXrefEntity::getCardNum))
                .toList();
        List<TransactionCategoryBalanceEntity> tcatBals = transactionCategoryBalanceRepository.findAll().stream()
                .sorted(Comparator.comparing(TransactionCategoryBalanceEntity::getAcctId)
                        .thenComparing(TransactionCategoryBalanceEntity::getTranTypeCd)
                        .thenComparing(TransactionCategoryBalanceEntity::getTranCatCd))
                .toList();
        List<TransactionEntity> transactions = transactionRepository.findAll().stream()
                .sorted(Comparator.comparing(TransactionEntity::getTranId))
                .toList();
        List<PendingAuthSummaryEntity> authSummaries = pendingAuthSummaryRepository.findAll().stream()
                .sorted(Comparator.comparing(PendingAuthSummaryEntity::getAcctId))
                .toList();
        List<PendingAuthDetailEntity> authDetails = pendingAuthDetailRepository.findAll().stream()
                .sorted(Comparator.comparing(PendingAuthDetailEntity::getAcctId)
                        .thenComparing(PendingAuthDetailEntity::getAuthDate9c)
                        .thenComparing(PendingAuthDetailEntity::getAuthTime9c))
                .toList();

        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put(TABLE_USRSEC, (long) users.size());
        counts.put(TABLE_TRANTYPE, (long) tranTypes.size());
        counts.put(TABLE_TRANCATG, (long) tranCats.size());
        counts.put(TABLE_DISCGRP, (long) discGroups.size());
        counts.put(TABLE_CUSTDAT, (long) customers.size());
        counts.put(TABLE_ACCTDAT, (long) accounts.size());
        counts.put(TABLE_CARDDAT, (long) cards.size());
        counts.put(TABLE_CARDXREF, (long) xrefs.size());
        counts.put(TABLE_TCATBALF, (long) tcatBals.size());
        counts.put(TABLE_TRANSACT, (long) transactions.size());
        counts.put(TABLE_PENDING_AUTH_SUMMARY, (long) authSummaries.size());
        counts.put(TABLE_PENDING_AUTH_DETAIL, (long) authDetails.size());

        DataLoadReport.MonetaryTotals totals = new DataLoadReport.MonetaryTotals(
                sumMoney(accounts, AccountEntity::getCurrBal),
                sumMoney(accounts, AccountEntity::getCreditLimit),
                sumMoney(accounts, AccountEntity::getCashCreditLimit),
                sumMoney(accounts, AccountEntity::getCurrCycCredit),
                sumMoney(accounts, AccountEntity::getCurrCycDebit),
                sumMoney(tcatBals, TransactionCategoryBalanceEntity::getTranCatBal),
                sumMoney(transactions, TransactionEntity::getTranAmt),
                sumMoney(authSummaries, PendingAuthSummaryEntity::getApprovedAuthAmt),
                sumMoney(authSummaries, PendingAuthSummaryEntity::getDeclinedAuthAmt),
                sumMoney(authDetails, PendingAuthDetailEntity::getTransactionAmt),
                sumMoney(authDetails, PendingAuthDetailEntity::getApprovedAmt)
        );

        Map<String, String> checksums = new LinkedHashMap<>();
        checksums.put(TABLE_USRSEC, checksumRows(users, u -> join(
                u.getUserId(), u.getFirstName(), u.getLastName(), u.getPassword(), u.getUserType())));
        checksums.put(TABLE_TRANTYPE, checksumRows(tranTypes, t -> join(
                t.getTranType(), t.getTranTypeDesc())));
        checksums.put(TABLE_TRANCATG, checksumRows(tranCats, c -> join(
                c.getTranType(), c.getTranCatCd(), c.getTranCatTypeDesc())));
        checksums.put(TABLE_DISCGRP, checksumRows(discGroups, d -> join(
                d.getAcctGroupId(), d.getTranTypeCd(), d.getTranCatCd(), money(d.getIntRate()))));
        checksums.put(TABLE_CUSTDAT, checksumRows(customers, c -> join(
                c.getCustId(), c.getFirstName(), c.getMiddleName(), c.getLastName(),
                c.getAddrLine1(), c.getAddrLine2(), c.getAddrLine3(),
                c.getAddrStateCd(), c.getAddrCountryCd(), c.getAddrZip(),
                c.getPhoneNum1(), c.getPhoneNum2(), c.getSsn(), c.getGovtIssuedId(),
                c.getDobYyyyMmDd(), c.getEftAccountId(), c.getPriCardHolderInd(), c.getFicoCreditScore())));
        checksums.put(TABLE_ACCTDAT, checksumRows(accounts, a -> join(
                a.getAcctId(), a.getActiveStatus(), money(a.getCurrBal()), money(a.getCreditLimit()),
                money(a.getCashCreditLimit()), a.getOpenDate(), a.getExpirationDate(), a.getReissueDate(),
                money(a.getCurrCycCredit()), money(a.getCurrCycDebit()), a.getAddrZip(), a.getGroupId())));
        checksums.put(TABLE_CARDDAT, checksumRows(cards, c -> join(
                c.getCardNum(), c.getAcctId(), c.getCvvCd(), c.getEmbossedName(),
                c.getExpirationDate(), c.getActiveStatus())));
        checksums.put(TABLE_CARDXREF, checksumRows(xrefs, x -> join(
                x.getCardNum(), x.getCustId(), x.getAcctId())));
        checksums.put(TABLE_TCATBALF, checksumRows(tcatBals, b -> join(
                b.getAcctId(), b.getTranTypeCd(), b.getTranCatCd(), money(b.getTranCatBal()))));
        checksums.put(TABLE_TRANSACT, checksumRows(transactions, t -> join(
                t.getTranId(), t.getTranTypeCd(), t.getTranCatCd(), t.getTranSource(),
                t.getTranDesc(), money(t.getTranAmt()), t.getTranMerchantId(),
                t.getTranMerchantName(), t.getTranMerchantCity(), t.getTranMerchantZip(),
                t.getTranCardNum(), t.getTranOrigTs(), t.getTranProcTs())));
        checksums.put(TABLE_PENDING_AUTH_SUMMARY, checksumRows(authSummaries, s -> join(
                s.getAcctId(), s.getCustId(), s.getAuthStatus(), s.getAcctStatus(),
                money(s.getCreditLimit()), money(s.getCashLimit()),
                money(s.getCreditBalance()), money(s.getCashBalance()),
                s.getApprovedAuthCnt(), s.getDeclinedAuthCnt(),
                money(s.getApprovedAuthAmt()), money(s.getDeclinedAuthAmt()))));
        checksums.put(TABLE_PENDING_AUTH_DETAIL, checksumRows(authDetails, d -> join(
                d.getAcctId(), d.getAuthDate9c(), d.getAuthTime9c(),
                d.getAuthOrigDate(), d.getAuthOrigTime(), d.getCardNum(),
                d.getAuthType(), d.getCardExpiryDate(), d.getMessageType(),
                d.getMessageSource(), d.getAuthIdCode(), d.getAuthRespCode(),
                d.getAuthRespReason(), d.getProcessingCode(),
                money(d.getTransactionAmt()), money(d.getApprovedAmt()),
                d.getMerchantCategoryCode(), d.getAcquirerCountryCode(), d.getPosEntryMode(),
                d.getMerchantId(), d.getMerchantName(), d.getMerchantCity(),
                d.getMerchantState(), d.getMerchantZip(), d.getTransactionId(),
                d.getMatchStatus(), d.getAuthFraud(), d.getFraudRptDate())));

        String overallChecksum = computeOverallChecksum(counts, checksums);
        return new DataLoadReport(format, counts, skippedPlaceholderRecords, totals, checksums, overallChecksum);
    }

    private List<UserSecurityEntity> loadUsers(Path asciiDir, Path ebcdicDir, DataFormat format) {
        Path asciiFile = asciiDir.resolve("usrsec.txt");
        Path ebcdicFile = ebcdicDir.resolve("AWS.M2.CARDDEMO.USRSEC.PS");
        if (format == DataFormat.ASCII && Files.isRegularFile(asciiFile)) {
            return parseAsciiLines(asciiFile, UserSecurityRecordCodec::parseAscii);
        }
        return parseEbcdicRecords(ebcdicFile, UserSecurityRecordCodec.RECORD_LENGTH, UserSecurityRecordCodec::parseEbcdic);
    }

    private long loadTransactions(Path asciiDir, Path ebcdicDir, DataFormat format) {
        long skipped = 0;
        if (format == DataFormat.ASCII) {
            TransactionLoadResult res = loadTransactionsFromFile(asciiDir.resolve("dailytran.txt"), DataFormat.ASCII);
            skipped += res.skippedPlaceholderCount();
        } else {
            TransactionLoadResult mainRes = loadTransactionsFromFile(
                    ebcdicDir.resolve("AWS.M2.CARDDEMO.DALYTRAN.PS"), DataFormat.EBCDIC);
            skipped += mainRes.skippedPlaceholderCount();

            Path initFile = ebcdicDir.resolve("AWS.M2.CARDDEMO.DALYTRAN.PS.INIT");
            if (Files.isRegularFile(initFile)) {
                TransactionLoadResult initRes = loadTransactionsFromFile(initFile, DataFormat.EBCDIC);
                skipped += initRes.skippedPlaceholderCount();
            }
        }
        return skipped;
    }

    private static <T> List<T> loadFixedRecords(
            Path asciiFile,
            Path ebcdicFile,
            DataFormat format,
            int recordLength,
            Function<String, T> asciiParser,
            BiFunction<byte[], Integer, T> ebcdicParser) {
        if (format == DataFormat.ASCII) {
            return parseAsciiLines(asciiFile, asciiParser);
        }
        return parseEbcdicRecords(ebcdicFile, recordLength, ebcdicParser);
    }

    private static <T> List<T> parseAsciiLines(Path file, Function<String, T> parser) {
        List<T> out = new ArrayList<>();
        for (String line : readLines(file)) {
            if (!line.isEmpty()) {
                out.add(parser.apply(line));
            }
        }
        return out;
    }

    private static <T> List<T> parseEbcdicRecords(
            Path file,
            int recordLength,
            BiFunction<byte[], Integer, T> parser) {
        byte[] bytes = readBytes(file);
        validateFixedLength(file, bytes.length, recordLength);
        List<T> out = new ArrayList<>(bytes.length / recordLength);
        for (int offset = 0; offset < bytes.length; offset += recordLength) {
            out.add(parser.apply(bytes, offset));
        }
        return out;
    }

    private static void validateFixedLength(Path file, int byteLength, int recordLength) {
        if (byteLength % recordLength != 0) {
            throw new IllegalArgumentException(
                    "Fixed-length EBCDIC file " + file + " size " + byteLength
                            + " is not a multiple of record length " + recordLength);
        }
    }

    private static List<String> readLines(Path file) {
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read ASCII data file: " + file, e);
        }
    }

    private static byte[] readBytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read binary data file: " + file, e);
        }
    }

    private static <T> BigDecimal sumMoney(List<T> rows, Function<T, BigDecimal> extractor) {
        BigDecimal sum = ZERO_MONEY;
        for (T row : rows) {
            BigDecimal val = extractor.apply(row);
            if (val != null) {
                sum = sum.add(val);
            }
        }
        return sum.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static String money(BigDecimal val) {
        return (val == null ? ZERO_MONEY : val.setScale(2, RoundingMode.UNNECESSARY)).toPlainString();
    }

    private static String join(Object... fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                sb.append('|');
            }
            sb.append(fields[i] == null ? "" : fields[i]);
        }
        return sb.toString();
    }

    private static <T> String checksumRows(List<T> rows, Function<T, String> canonicalizer) {
        MessageDigest digest = sha256();
        for (T row : rows) {
            digest.update(canonicalizer.apply(row).getBytes(StandardCharsets.UTF_8));
            digest.update((byte) '\n');
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static String computeOverallChecksum(Map<String, Long> counts, Map<String, String> checksums) {
        MessageDigest digest = sha256();
        for (String table : LOAD_ORDER) {
            String entry = table + "=" + counts.getOrDefault(table, 0L) + ":" + checksums.getOrDefault(table, "") + "\n";
            digest.update(entry.getBytes(StandardCharsets.UTF_8));
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
