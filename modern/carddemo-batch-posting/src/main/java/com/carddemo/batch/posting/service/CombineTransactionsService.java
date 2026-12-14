package com.carddemo.batch.posting.service;

import com.carddemo.batch.posting.io.FixedWidthRecordIo;
import com.carddemo.batch.posting.model.CombTranResult;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Migration of {@code COMBTRAN.jcl}:
 * combines backed-up transactions ({@code TRANSACT.BKUP(0)}) with daily/system-generated
 * transactions ({@code SYSTRAN(0)} / {@code DALYTRAN}), sorts by {@code tran_id} ascending
 * ({@code SORT FIELDS=(TRAN-ID,A)}), writes {@code TRANSACT.COMBINED(+1)}, and optionally
 * loads the combined dataset into {@code transact} ({@code REPRO INFILE(TRANSACT) OUTFILE(TRANVSAM)}).
 */
@Service
public class CombineTransactionsService {

    private final TransactionRepository transactionRepository;

    public CombineTransactionsService(TransactionRepository transactionRepository) {
        this.transactionRepository = Objects.requireNonNull(transactionRepository, "transactionRepository must not be null");
    }

    /**
     * Combines {@code backupFile} and {@code dailyOrSysTranFile}, sorts by {@code tran_id} ascending,
     * writes {@code combinedOutputFile} (if non-null), and loads into PostgreSQL {@code transact}
     * when {@code loadToDatabase} is {@code true}.
     */
    @Transactional
    public CombTranResult combineTransactions(
            Path backupFile,
            Path dailyOrSysTranFile,
            Path combinedOutputFile,
            boolean loadToDatabase) throws IOException {
        List<TransactionEntity> backupRecords = readTransactionsIfPresent(backupFile);
        List<TransactionEntity> dailyRecords = readTransactionsIfPresent(dailyOrSysTranFile);

        List<TransactionEntity> combined = mergeAndSortByTranId(backupRecords, dailyRecords);

        if (combinedOutputFile != null) {
            List<String> lines = combined.stream()
                    .map(TransactionRecordCodec::formatAscii)
                    .toList();
            FixedWidthRecordIo.writeLineSequential(
                    combinedOutputFile, lines, TransactionRecordCodec.RECORD_LENGTH);
        }

        int loaded = 0;
        if (loadToDatabase && !combined.isEmpty()) {
            // Deduplicate by tran_id (latest wins) before upserting into primary-keyed transact table
            Map<String, TransactionEntity> byId = new LinkedHashMap<>();
            for (TransactionEntity entity : combined) {
                byId.put(entity.getTranId(), entity);
            }
            transactionRepository.saveAll(byId.values());
            transactionRepository.flush();
            loaded = byId.size();
        }

        return new CombTranResult(
                backupRecords.size(),
                dailyRecords.size(),
                combined.size(),
                loaded,
                combinedOutputFile);
    }

    /**
     * File-mode combine: merges and sorts {@code backupFile} + {@code dailyOrSysTranFile}
     * by {@code tran_id} ascending into {@code combinedOutputFile} without touching PostgreSQL.
     */
    public static CombTranResult combineTransactionsFileMode(
            Path backupFile,
            Path dailyOrSysTranFile,
            Path combinedOutputFile) throws IOException {
        Objects.requireNonNull(combinedOutputFile, "combinedOutputFile must not be null");
        List<TransactionEntity> backupRecords = readTransactionsIfPresent(backupFile);
        List<TransactionEntity> dailyRecords = readTransactionsIfPresent(dailyOrSysTranFile);
        List<TransactionEntity> combined = mergeAndSortByTranId(backupRecords, dailyRecords);

        List<String> lines = combined.stream()
                .map(TransactionRecordCodec::formatAscii)
                .toList();
        FixedWidthRecordIo.writeLineSequential(combinedOutputFile, lines, TransactionRecordCodec.RECORD_LENGTH);

        return new CombTranResult(
                backupRecords.size(),
                dailyRecords.size(),
                combined.size(),
                0,
                combinedOutputFile);
    }

    private static List<TransactionEntity> readTransactionsIfPresent(Path file) throws IOException {
        if (file == null || !Files.exists(file)) {
            return List.of();
        }
        List<TransactionEntity> records = new ArrayList<>();
        for (String line : FixedWidthRecordIo.readRecords(file, TransactionRecordCodec.RECORD_LENGTH)) {
            TransactionRecordCodec.parseAsciiOrEmpty(line).ifPresent(records::add);
        }
        return records;
    }

    private static List<TransactionEntity> mergeAndSortByTranId(
            List<TransactionEntity> backupRecords,
            List<TransactionEntity> dailyRecords) {
        List<TransactionEntity> combined = new ArrayList<>(backupRecords.size() + dailyRecords.size());
        combined.addAll(backupRecords);
        combined.addAll(dailyRecords);
        combined.sort(Comparator.comparing(t -> EbcdicCodec.padRight(t.getTranId(), 16)));
        return combined;
    }
}
