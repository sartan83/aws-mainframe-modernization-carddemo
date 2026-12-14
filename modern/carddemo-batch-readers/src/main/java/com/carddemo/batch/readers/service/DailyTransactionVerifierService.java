package com.carddemo.batch.readers.service;

import com.carddemo.batch.readers.io.FixedWidthFileIO;
import com.carddemo.batch.readers.model.DailyTranVerifyResult;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Migrated {@code CBTRN01C.cbl}: reads {@code DALYTRAN} records (from PostgreSQL or a fixed-width
 * ASCII/EBCDIC file) and cross-verifies each transaction's card number against {@code CARDXREF}
 * and its account ID against {@code ACCTDAT}, logging missing card/account notices.
 */
@Service
public class DailyTransactionVerifierService {

    private static final Logger log = LoggerFactory.getLogger(DailyTransactionVerifierService.class);

    public static final String START_BANNER = "START OF EXECUTION OF PROGRAM CBTRN01C";
    public static final String END_BANNER = "END OF EXECUTION OF PROGRAM CBTRN01C";

    private final TransactionRepository transactionRepository;
    private final CardXrefRepository cardXrefRepository;
    private final AccountRepository accountRepository;

    public DailyTransactionVerifierService(
            @Nullable TransactionRepository transactionRepository,
            @Nullable CardXrefRepository cardXrefRepository,
            @Nullable AccountRepository accountRepository) {
        this.transactionRepository = transactionRepository;
        this.cardXrefRepository = cardXrefRepository;
        this.accountRepository = accountRepository;
    }

    /**
     * Verifies daily transactions using either PostgreSQL repositories or fixed-width files.
     * In {@link DataSourceMode#POSTGRES} mode, if {@code dalytranFile} is non-null it is read as an ASCII
     * daily transaction file and cross-verified against PostgreSQL {@code CARDXREF}/{@code ACCTDAT};
     * otherwise transactions are loaded from {@link TransactionRepository}.
     */
    public DailyTranVerifyResult verify(
            DataSourceMode mode,
            Path dalytranFile,
            Path xrefFile,
            Path acctFile,
            Path outputFile) throws IOException {

        LoadedTransactions loaded = loadDailyTransactions(mode, dalytranFile);
        Map<String, CardXrefEntity> xrefMap = loadXrefIndex(mode, xrefFile);
        Set<Long> accountIds = loadAccountIds(mode, acctFile);

        List<String> displayLines = new ArrayList<>();
        List<String> notices = new ArrayList<>();
        displayLines.add(START_BANNER);

        int verified = 0;
        int missingXref = 0;
        int missingAccount = 0;

        for (TransactionEntity tran : loaded.transactions()) {
            displayLines.add(TransactionRecordCodec.formatAscii(tran));
            String cardNum = tran.getTranCardNum() == null ? "" : tran.getTranCardNum().trim();
            CardXrefEntity xref = xrefMap.get(cardNum);
            if (xref != null) {
                displayLines.add("SUCCESSFUL READ OF XREF");
                displayLines.add("CARD NUMBER: " + EbcdicCodec.padRight(xref.getCardNum(), 16));
                displayLines.add("ACCOUNT ID : " + EbcdicCodec.padLeftZero(xref.getAcctId(), 11));
                displayLines.add("CUSTOMER ID: " + EbcdicCodec.padLeftZero(xref.getCustId(), 9));

                if (accountIds.contains(xref.getAcctId())) {
                    displayLines.add("SUCCESSFUL READ OF ACCOUNT FILE");
                    verified++;
                } else {
                    displayLines.add("INVALID ACCOUNT NUMBER FOUND");
                    String notice = "ACCOUNT " + EbcdicCodec.padLeftZero(xref.getAcctId(), 11) + " NOT FOUND";
                    displayLines.add(notice);
                    notices.add(notice);
                    log.warn(notice);
                    missingAccount++;
                }
            } else {
                displayLines.add("INVALID CARD NUMBER FOR XREF");
                String notice = "CARD NUMBER " + EbcdicCodec.padRight(cardNum, 16)
                        + " COULD NOT BE VERIFIED. SKIPPING TRANSACTION ID-"
                        + EbcdicCodec.padRight(tran.getTranId(), 16);
                displayLines.add(notice);
                notices.add(notice);
                log.warn(notice);
                missingXref++;
            }
        }

        displayLines.add(END_BANNER);

        if (outputFile != null) {
            FixedWidthFileIO.writeAsciiLines(outputFile, displayLines);
        }

        return new DailyTranVerifyResult(
                loaded.transactions().size(),
                verified,
                missingXref,
                missingAccount,
                loaded.skippedLowValues(),
                displayLines,
                notices
        );
    }

    private record LoadedTransactions(List<TransactionEntity> transactions, int skippedLowValues) {
    }

    private LoadedTransactions loadDailyTransactions(DataSourceMode mode, Path dalytranFile) throws IOException {
        if (mode == DataSourceMode.POSTGRES && dalytranFile == null) {
            if (transactionRepository == null) {
                throw new IllegalStateException("TransactionRepository is required for POSTGRES mode without dalytranFile");
            }
            return new LoadedTransactions(
                    transactionRepository.findAll(Sort.by(Sort.Direction.ASC, "tranId")), 0);
        }
        if (dalytranFile == null) {
            throw new IllegalArgumentException("dalytranFile is required for mode " + mode);
        }
        if (mode == DataSourceMode.EBCDIC_FILE) {
            byte[] all = Files.readAllBytes(dalytranFile);
            int recLen = TransactionRecordCodec.RECORD_LENGTH;
            if (all.length % recLen != 0) {
                throw new IllegalArgumentException(
                        "EBCDIC DALYTRAN file size " + all.length + " is not a multiple of " + recLen);
            }
            int count = all.length / recLen;
            List<TransactionEntity> list = new ArrayList<>(count);
            int skipped = 0;
            for (int i = 0; i < count; i++) {
                Optional<TransactionEntity> parsed = TransactionRecordCodec.parseEbcdicOrEmpty(all, i * recLen);
                if (parsed.isPresent()) {
                    list.add(parsed.get());
                } else {
                    skipped++;
                }
            }
            return new LoadedTransactions(list, skipped);
        }

        List<String> lines = Files.readAllLines(dalytranFile, StandardCharsets.ISO_8859_1);
        List<TransactionEntity> list = new ArrayList<>(lines.size());
        int skipped = 0;
        for (String line : lines) {
            if (line.isEmpty()) {
                continue;
            }
            Optional<TransactionEntity> parsed = TransactionRecordCodec.parseAsciiOrEmpty(line);
            if (parsed.isPresent()) {
                list.add(parsed.get());
            } else {
                skipped++;
            }
        }
        return new LoadedTransactions(list, skipped);
    }

    private Map<String, CardXrefEntity> loadXrefIndex(DataSourceMode mode, Path xrefFile) throws IOException {
        List<CardXrefEntity> xrefs = switch (mode) {
            case POSTGRES -> {
                if (cardXrefRepository == null) {
                    throw new IllegalStateException("CardXrefRepository is required for POSTGRES mode");
                }
                yield cardXrefRepository.findAllByOrderByCardNumAsc();
            }
            case ASCII_FILE -> {
                if (xrefFile == null) {
                    throw new IllegalArgumentException("xrefFile is required for ASCII_FILE mode");
                }
                yield FixedWidthFileIO.readAsciiLines(xrefFile, CardXrefRecordCodec::parseAscii);
            }
            case EBCDIC_FILE -> {
                if (xrefFile == null) {
                    throw new IllegalArgumentException("xrefFile is required for EBCDIC_FILE mode");
                }
                yield FixedWidthFileIO.readEbcdicRecords(
                        xrefFile, CardXrefRecordCodec.RECORD_LENGTH, CardXrefRecordCodec::parseEbcdic);
            }
        };
        Map<String, CardXrefEntity> map = new HashMap<>(xrefs.size() * 2);
        for (CardXrefEntity xref : xrefs) {
            map.put(xref.getCardNum().trim(), xref);
        }
        return map;
    }

    private Set<Long> loadAccountIds(DataSourceMode mode, Path acctFile) throws IOException {
        List<AccountEntity> accounts = switch (mode) {
            case POSTGRES -> {
                if (accountRepository == null) {
                    throw new IllegalStateException("AccountRepository is required for POSTGRES mode");
                }
                yield accountRepository.findAll();
            }
            case ASCII_FILE -> {
                if (acctFile == null) {
                    throw new IllegalArgumentException("acctFile is required for ASCII_FILE mode");
                }
                yield FixedWidthFileIO.readAsciiLines(acctFile, AccountRecordCodec::parseAscii);
            }
            case EBCDIC_FILE -> {
                if (acctFile == null) {
                    throw new IllegalArgumentException("acctFile is required for EBCDIC_FILE mode");
                }
                yield FixedWidthFileIO.readEbcdicRecords(
                        acctFile, AccountRecordCodec.RECORD_LENGTH, AccountRecordCodec::parseEbcdic);
            }
        };
        Set<Long> ids = new HashSet<>(accounts.size() * 2);
        for (AccountEntity acct : accounts) {
            ids.add(acct.getAcctId());
        }
        return ids;
    }
}
