package com.carddemo.batch.orchestrator.jobs;

import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionTypeEntity;
import com.carddemo.data.repository.TransactionCategoryRepository;
import com.carddemo.data.repository.TransactionTypeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of {@code COBTUPDT.cbl} / {@code MNTTRDB2.jcl} (DB2 Transaction Type Batch Maintenance).
 *
 * <p>Reads 53-byte sequential records from {@code INPFILE}:
 * <ul>
 *   <li>Col 1: action ({@code A}=Insert, {@code U}=Update, {@code D}=Delete, {@code *}=Comment)</li>
 *   <li>Cols 2-3: {@code tran_type} (2 chars)</li>
 *   <li>Cols 4-53: {@code tran_type_desc} (up to 50 chars)</li>
 * </ul>
 * Enforces {@code trancatg} foreign-key referential integrity on delete (mirroring DB2 {@code ON DELETE RESTRICT}
 * / {@code SQLCODE -532}), with optional {@code cascadeCategories} override.
 */
@Service
public class CobtupdtBatchService {

    private static final Logger log = LoggerFactory.getLogger(CobtupdtBatchService.class);

    public static final int FIXED_RECORD_LENGTH = 53;

    public record UpdateSummary(
            int recordsProcessed,
            int inserted,
            int updated,
            int deleted,
            int categoriesDeleted,
            int commentsIgnored
    ) {
    }

    private final TransactionTypeRepository transactionTypeRepository;
    private final TransactionCategoryRepository transactionCategoryRepository;

    public CobtupdtBatchService(
            TransactionTypeRepository transactionTypeRepository,
            TransactionCategoryRepository transactionCategoryRepository) {
        this.transactionTypeRepository = transactionTypeRepository;
        this.transactionCategoryRepository = transactionCategoryRepository;
    }

    @Transactional
    public UpdateSummary processFile(Path inputFile, boolean ebcdicFixed, boolean cascadeCategories) {
        if (inputFile == null || !Files.isRegularFile(inputFile)) {
            throw new IllegalArgumentException("COBTUPDT input file does not exist: " + inputFile);
        }
        List<String> records = ebcdicFixed ? readFixedEbcdicRecords(inputFile) : readUtf8Lines(inputFile);

        int recordsProcessed = 0;
        int inserted = 0;
        int updated = 0;
        int deleted = 0;
        int categoriesDeleted = 0;
        int commentsIgnored = 0;

        for (int lineNo = 1; lineNo <= records.size(); lineNo++) {
            final int recordNumber = lineNo;
            String line = records.get(lineNo - 1);
            if (line == null || line.isEmpty()) {
                continue;
            }
            char action = line.charAt(0);
            if (action == '*') {
                commentsIgnored++;
                continue;
            }
            recordsProcessed++;

            String tranType = extractField(line, 1, 2).trim();
            String tranDesc = extractField(line, 3, 50).stripTrailing();

            switch (action) {
                case 'A' -> {
                    requireValidTranType(tranType, recordNumber);
                    if (transactionTypeRepository.existsById(tranType)) {
                        throw new IllegalStateException(
                                "Error accessing: TRANSACTION_TYPE table. SQLCODE: -803 (duplicate key '"
                                        + tranType + "' at record " + recordNumber + ")");
                    }
                    transactionTypeRepository.save(new TransactionTypeEntity(tranType, tranDesc));
                    inserted++;
                }
                case 'U' -> {
                    requireValidTranType(tranType, recordNumber);
                    TransactionTypeEntity existing = transactionTypeRepository.findById(tranType)
                            .orElseThrow(() -> new IllegalStateException(
                                    "No records found. (SQLCODE +100 for update tranType='"
                                            + tranType + "' at record " + recordNumber + ")"));
                    existing.setTranTypeDesc(tranDesc);
                    transactionTypeRepository.save(existing);
                    updated++;
                }
                case 'D' -> {
                    requireValidTranType(tranType, recordNumber);
                    TransactionTypeEntity existing = transactionTypeRepository.findById(tranType)
                            .orElseThrow(() -> new IllegalStateException(
                                    "No records found. (SQLCODE +100 for delete tranType='"
                                            + tranType + "' at record " + recordNumber + ")"));
                    List<TransactionCategoryEntity> linkedCategories =
                            transactionCategoryRepository.findByTranTypeOrderByTranCatCdAsc(tranType);
                    if (!linkedCategories.isEmpty()) {
                        if (!cascadeCategories) {
                            throw new IllegalStateException(
                                    "Error accessing: TRANSACTION_TYPE table. SQLCODE: -532 (referenced by "
                                            + linkedCategories.size() + " trancatg rows for tranType='"
                                            + tranType + "' at record " + recordNumber + ")");
                        }
                        transactionCategoryRepository.deleteAll(linkedCategories);
                        transactionCategoryRepository.flush();
                        categoriesDeleted += linkedCategories.size();
                    }
                    transactionTypeRepository.delete(existing);
                    deleted++;
                }
                default -> throw new IllegalArgumentException(
                        "ERROR: TYPE NOT VALID ('" + action + "' at record " + recordNumber + ")");
            }
        }
        transactionTypeRepository.flush();

        log.info("COBTUPDT completed: processed={} inserted={} updated={} deleted={} categoriesDeleted={} comments={}",
                recordsProcessed, inserted, updated, deleted, categoriesDeleted, commentsIgnored);

        return new UpdateSummary(recordsProcessed, inserted, updated, deleted, categoriesDeleted, commentsIgnored);
    }

    private void requireValidTranType(String tranType, int lineNo) {
        if (tranType.isEmpty() || tranType.length() > 2) {
            throw new IllegalArgumentException(
                    "Invalid transaction type code '" + tranType + "' at record " + lineNo);
        }
    }

    private static String extractField(String line, int start, int maxLen) {
        if (line.length() <= start) {
            return "";
        }
        int end = Math.min(line.length(), start + maxLen);
        return line.substring(start, end);
    }

    private List<String> readUtf8Lines(Path file) {
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read COBTUPDT input file " + file, e);
        }
    }

    private List<String> readFixedEbcdicRecords(Path file) {
        try {
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length % FIXED_RECORD_LENGTH != 0) {
                throw new IllegalArgumentException(
                        "EBCDIC COBTUPDT file length " + bytes.length + " is not a multiple of " + FIXED_RECORD_LENGTH);
            }
            List<String> records = new ArrayList<>(bytes.length / FIXED_RECORD_LENGTH);
            for (int off = 0; off < bytes.length; off += FIXED_RECORD_LENGTH) {
                records.add(EbcdicCodec.decode(bytes, off, FIXED_RECORD_LENGTH));
            }
            return records;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read EBCDIC COBTUPDT input file " + file, e);
        }
    }
}
