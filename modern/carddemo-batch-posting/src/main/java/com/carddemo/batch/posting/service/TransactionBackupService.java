package com.carddemo.batch.posting.service;

import com.carddemo.batch.posting.io.FixedWidthRecordIo;
import com.carddemo.batch.posting.model.TranBkpResult;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.TransactionRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Migration of {@code TRANBKP.jcl}:
 * backs up {@code transact} ({@code TRANSACT.VSAM.KSDS}) to a 350-byte sequential snapshot file
 * ({@code TRANSACT.BKUP(+1)}), and optionally clears {@code transact} (matching {@code IDCAMS DELETE/DEFINE}).
 */
@Service
public class TransactionBackupService {

    private final TransactionRepository transactionRepository;

    public TransactionBackupService(TransactionRepository transactionRepository) {
        this.transactionRepository = Objects.requireNonNull(transactionRepository, "transactionRepository must not be null");
    }

    /**
     * Backs up all transactions from PostgreSQL ordered by {@code tran_id} ascending to {@code backupOutputFile}.
     * When {@code deleteAfterBackup} is {@code true}, deletes all rows from {@code transact} after writing
     * the backup (mirroring {@code TRANBKP.jcl} {@code STEP05}/{@code STEP10}).
     */
    @Transactional
    public TranBkpResult backupTransactions(Path backupOutputFile, boolean deleteAfterBackup) throws IOException {
        Objects.requireNonNull(backupOutputFile, "backupOutputFile must not be null");
        List<TransactionEntity> all = transactionRepository.findAll(Sort.by(Sort.Direction.ASC, "tranId"));
        List<String> lines = all.stream()
                .map(TransactionRecordCodec::formatAscii)
                .toList();
        FixedWidthRecordIo.writeLineSequential(backupOutputFile, lines, TransactionRecordCodec.RECORD_LENGTH);

        int deletedCount = 0;
        if (deleteAfterBackup && !all.isEmpty()) {
            deletedCount = all.size();
            transactionRepository.deleteAllInBatch();
            transactionRepository.flush();
        }
        return new TranBkpResult(all.size(), deletedCount, backupOutputFile);
    }

    /**
     * File-mode backup: reads 350-byte transaction records from {@code sourceTranFile},
     * sorts by {@code tran_id} ascending, and writes to {@code backupOutputFile}.
     */
    public static TranBkpResult backupTransactionsFileMode(
            Path sourceTranFile, Path backupOutputFile) throws IOException {
        Objects.requireNonNull(sourceTranFile, "sourceTranFile must not be null");
        Objects.requireNonNull(backupOutputFile, "backupOutputFile must not be null");

        List<TransactionEntity> records = new ArrayList<>();
        for (String line : FixedWidthRecordIo.readRecords(sourceTranFile, TransactionRecordCodec.RECORD_LENGTH)) {
            TransactionRecordCodec.parseAsciiOrEmpty(line).ifPresent(records::add);
        }
        records.sort(Comparator.comparing(t -> EbcdicCodec.padRight(t.getTranId(), 16)));

        List<String> lines = records.stream()
                .map(TransactionRecordCodec::formatAscii)
                .toList();
        FixedWidthRecordIo.writeLineSequential(backupOutputFile, lines, TransactionRecordCodec.RECORD_LENGTH);
        return new TranBkpResult(records.size(), 0, backupOutputFile);
    }
}
