package com.carddemo.batch.readers.service;

import com.carddemo.batch.readers.io.FixedWidthFileIO;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.batch.readers.model.DatasetType;
import com.carddemo.batch.readers.model.ReproResult;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.CardRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.CustomerRecordCodec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.TransactionCategoryBalanceRecordCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.TransactionCategoryBalanceRepository;
import com.carddemo.data.repository.TransactionRepository;
import org.springframework.data.domain.Sort;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Migrated {@code IDCAMS REPRO} / {@code PROC=REPROC} / {@code IEFBR14} utility equivalents:
 * <ul>
 *     <li>File-to-file copy and encoding conversion (ASCII &lt;-&gt; EBCDIC) with optional LOW-VALUES filtering</li>
 *     <li>PostgreSQL-to-file unload ({@code REPRO} KSDS -&gt; PS backup)</li>
 *     <li>File-to-PostgreSQL load ({@code REPRO} PS -&gt; KSDS reload)</li>
 *     <li>Dataset pre-delete ({@code IEFBR14} / {@code IDCAMS DELETE})</li>
 * </ul>
 */
@Service
public class ReproUtilityService {

    private final AccountRepository accountRepository;
    private final CardRepository cardRepository;
    private final CardXrefRepository cardXrefRepository;
    private final CustomerRepository customerRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionCategoryBalanceRepository tcatbalRepository;

    public ReproUtilityService(
            @Nullable AccountRepository accountRepository,
            @Nullable CardRepository cardRepository,
            @Nullable CardXrefRepository cardXrefRepository,
            @Nullable CustomerRepository customerRepository,
            @Nullable TransactionRepository transactionRepository,
            @Nullable TransactionCategoryBalanceRepository tcatbalRepository) {
        this.accountRepository = accountRepository;
        this.cardRepository = cardRepository;
        this.cardXrefRepository = cardXrefRepository;
        this.customerRepository = customerRepository;
        this.transactionRepository = transactionRepository;
        this.tcatbalRepository = tcatbalRepository;
    }

    /**
     * Equivalent of {@code IEFBR14} / {@code IDCAMS DELETE} with {@code DISP=(MOD,DELETE,DELETE)}.
     */
    public boolean deleteDatasetIfExists(Path path) throws IOException {
        return path != null && Files.deleteIfExists(path);
    }

    /**
     * File-to-file {@code REPRO} supporting ASCII-to-ASCII, EBCDIC-to-EBCDIC, ASCII-to-EBCDIC, and EBCDIC-to-ASCII.
     */
    public ReproResult reproFileToFile(
            Path sourceFile,
            DataSourceMode sourceEncoding,
            Path targetFile,
            DataSourceMode targetEncoding,
            int recordLength,
            boolean skipLowValues) throws IOException {

        if (sourceEncoding == DataSourceMode.POSTGRES || targetEncoding == DataSourceMode.POSTGRES) {
            throw new IllegalArgumentException("Use unloadFromPostgres / loadToPostgres for POSTGRES mode");
        }
        if (recordLength <= 0) {
            throw new IllegalArgumentException("recordLength must be positive: " + recordLength);
        }

        List<String> records = new ArrayList<>();
        int skipped = 0;

        if (sourceEncoding == DataSourceMode.ASCII_FILE) {
            for (String line : Files.readAllLines(sourceFile, StandardCharsets.ISO_8859_1)) {
                if (line.isEmpty()) {
                    continue;
                }
                if (skipLowValues && EbcdicCodec.isLowValuesPlaceholder(line, Math.min(16, line.length()))) {
                    skipped++;
                    continue;
                }
                records.add(EbcdicCodec.padRight(line, recordLength));
            }
        } else {
            byte[] bytes = Files.readAllBytes(sourceFile);
            if (bytes.length % recordLength != 0) {
                throw new IllegalArgumentException(
                        "EBCDIC source size " + bytes.length + " is not a multiple of " + recordLength);
            }
            int count = bytes.length / recordLength;
            for (int i = 0; i < count; i++) {
                int offset = i * recordLength;
                if (skipLowValues && EbcdicCodec.isLowValues(bytes, offset, Math.min(16, recordLength))) {
                    skipped++;
                    continue;
                }
                records.add(EbcdicCodec.decode(bytes, offset, recordLength));
            }
        }

        if (targetEncoding == DataSourceMode.ASCII_FILE) {
            FixedWidthFileIO.writeAsciiLines(targetFile, records);
        } else {
            List<byte[]> ebcdicRecords = new ArrayList<>(records.size());
            for (String rec : records) {
                ebcdicRecords.add(EbcdicCodec.encodeFixed(rec, recordLength));
            }
            FixedWidthFileIO.writeBinaryRecords(targetFile, ebcdicRecords);
        }

        return new ReproResult(records.size(), skipped, sourceFile.toString(), targetFile.toString());
    }

    /**
     * Unloads a PostgreSQL table to a fixed-width ASCII or EBCDIC file (VSAM KSDS -&gt; PS backup).
     */
    public ReproResult unloadFromPostgres(
            DatasetType datasetType,
            Path targetFile,
            DataSourceMode targetEncoding) throws IOException {

        if (targetEncoding == DataSourceMode.POSTGRES) {
            throw new IllegalArgumentException("targetEncoding must be ASCII_FILE or EBCDIC_FILE");
        }
        boolean ebcdic = targetEncoding == DataSourceMode.EBCDIC_FILE;

        int count = switch (datasetType) {
            case ACCTDAT -> {
                requireRepo(accountRepository, "AccountRepository");
                List<AccountEntity> rows = accountRepository.findAll(Sort.by(Sort.Direction.ASC, "acctId"));
                writeEntities(targetFile, ebcdic, rows, AccountRecordCodec::formatAscii, AccountRecordCodec::formatEbcdic);
                yield rows.size();
            }
            case CARDDAT -> {
                requireRepo(cardRepository, "CardRepository");
                List<CardEntity> rows = cardRepository.findAll(Sort.by(Sort.Direction.ASC, "cardNum"));
                writeEntities(targetFile, ebcdic, rows, CardRecordCodec::formatAscii, CardRecordCodec::formatEbcdic);
                yield rows.size();
            }
            case CARDXREF -> {
                requireRepo(cardXrefRepository, "CardXrefRepository");
                List<CardXrefEntity> rows = cardXrefRepository.findAllByOrderByCardNumAsc();
                writeEntities(targetFile, ebcdic, rows, CardXrefRecordCodec::formatAscii, CardXrefRecordCodec::formatEbcdic);
                yield rows.size();
            }
            case CUSTDAT -> {
                requireRepo(customerRepository, "CustomerRepository");
                List<CustomerEntity> rows = customerRepository.findAll(Sort.by(Sort.Direction.ASC, "custId"));
                writeEntities(targetFile, ebcdic, rows, CustomerRecordCodec::formatAscii, CustomerRecordCodec::formatEbcdic);
                yield rows.size();
            }
            case TRANSACT -> {
                requireRepo(transactionRepository, "TransactionRepository");
                List<TransactionEntity> rows = transactionRepository.findAll(Sort.by(Sort.Direction.ASC, "tranId"));
                writeEntities(targetFile, ebcdic, rows, TransactionRecordCodec::formatAscii, TransactionRecordCodec::formatEbcdic);
                yield rows.size();
            }
            case TCATBALF -> {
                requireRepo(tcatbalRepository, "TransactionCategoryBalanceRepository");
                List<TransactionCategoryBalanceEntity> rows =
                        tcatbalRepository.findAllByOrderByAcctIdAscTranTypeCdAscTranCatCdAsc();
                writeEntities(
                        targetFile,
                        ebcdic,
                        rows,
                        TransactionCategoryBalanceRecordCodec::formatAscii,
                        TransactionCategoryBalanceRecordCodec::formatEbcdic);
                yield rows.size();
            }
        };

        return new ReproResult(count, 0, "POSTGRES:" + datasetType, targetFile.toString());
    }

    /**
     * Loads a fixed-width ASCII or EBCDIC file into PostgreSQL (PS -&gt; VSAM KSDS reload).
     */
    @Transactional
    public ReproResult loadToPostgres(
            DatasetType datasetType,
            Path sourceFile,
            DataSourceMode sourceEncoding) throws IOException {

        if (sourceEncoding == DataSourceMode.POSTGRES) {
            throw new IllegalArgumentException("sourceEncoding must be ASCII_FILE or EBCDIC_FILE");
        }
        boolean ebcdic = sourceEncoding == DataSourceMode.EBCDIC_FILE;
        int skipped = 0;

        int count = switch (datasetType) {
            case ACCTDAT -> {
                requireRepo(accountRepository, "AccountRepository");
                List<AccountEntity> rows = ebcdic
                        ? FixedWidthFileIO.readEbcdicRecords(sourceFile, AccountRecordCodec.RECORD_LENGTH, AccountRecordCodec::parseEbcdic)
                        : FixedWidthFileIO.readAsciiLines(sourceFile, AccountRecordCodec::parseAscii);
                accountRepository.saveAll(rows);
                yield rows.size();
            }
            case CARDDAT -> {
                requireRepo(cardRepository, "CardRepository");
                List<CardEntity> rows = ebcdic
                        ? FixedWidthFileIO.readEbcdicRecords(sourceFile, CardRecordCodec.RECORD_LENGTH, CardRecordCodec::parseEbcdic)
                        : FixedWidthFileIO.readAsciiLines(sourceFile, CardRecordCodec::parseAscii);
                cardRepository.saveAll(rows);
                yield rows.size();
            }
            case CARDXREF -> {
                requireRepo(cardXrefRepository, "CardXrefRepository");
                List<CardXrefEntity> rows = ebcdic
                        ? FixedWidthFileIO.readEbcdicRecords(sourceFile, CardXrefRecordCodec.RECORD_LENGTH, CardXrefRecordCodec::parseEbcdic)
                        : FixedWidthFileIO.readAsciiLines(sourceFile, CardXrefRecordCodec::parseAscii);
                cardXrefRepository.saveAll(rows);
                yield rows.size();
            }
            case CUSTDAT -> {
                requireRepo(customerRepository, "CustomerRepository");
                List<CustomerEntity> rows = ebcdic
                        ? FixedWidthFileIO.readEbcdicRecords(sourceFile, CustomerRecordCodec.RECORD_LENGTH, CustomerRecordCodec::parseEbcdic)
                        : FixedWidthFileIO.readAsciiLines(sourceFile, CustomerRecordCodec::parseAscii);
                customerRepository.saveAll(rows);
                yield rows.size();
            }
            case TRANSACT -> {
                requireRepo(transactionRepository, "TransactionRepository");
                List<TransactionEntity> rows = new ArrayList<>();
                if (ebcdic) {
                    byte[] bytes = Files.readAllBytes(sourceFile);
                    int recLen = TransactionRecordCodec.RECORD_LENGTH;
                    if (bytes.length % recLen != 0) {
                        throw new IllegalArgumentException("EBCDIC TRANSACT size not multiple of " + recLen);
                    }
                    for (int i = 0; i < bytes.length / recLen; i++) {
                        Optional<TransactionEntity> opt = TransactionRecordCodec.parseEbcdicOrEmpty(bytes, i * recLen);
                        if (opt.isPresent()) {
                            rows.add(opt.get());
                        } else {
                            skipped++;
                        }
                    }
                } else {
                    for (String line : Files.readAllLines(sourceFile, StandardCharsets.ISO_8859_1)) {
                        if (line.isEmpty()) {
                            continue;
                        }
                        Optional<TransactionEntity> opt = TransactionRecordCodec.parseAsciiOrEmpty(line);
                        if (opt.isPresent()) {
                            rows.add(opt.get());
                        } else {
                            skipped++;
                        }
                    }
                }
                transactionRepository.saveAll(rows);
                yield rows.size();
            }
            case TCATBALF -> {
                requireRepo(tcatbalRepository, "TransactionCategoryBalanceRepository");
                List<TransactionCategoryBalanceEntity> rows = ebcdic
                        ? FixedWidthFileIO.readEbcdicRecords(
                                sourceFile,
                                TransactionCategoryBalanceRecordCodec.RECORD_LENGTH,
                                TransactionCategoryBalanceRecordCodec::parseEbcdic)
                        : FixedWidthFileIO.readAsciiLines(sourceFile, TransactionCategoryBalanceRecordCodec::parseAscii);
                tcatbalRepository.saveAll(rows);
                yield rows.size();
            }
        };

        return new ReproResult(count, skipped, sourceFile.toString(), "POSTGRES:" + datasetType);
    }

    private static <T> void writeEntities(
            Path targetFile,
            boolean ebcdic,
            List<T> rows,
            java.util.function.Function<T, String> asciiFormatter,
            java.util.function.Function<T, byte[]> ebcdicFormatter) throws IOException {
        if (ebcdic) {
            List<byte[]> binary = new ArrayList<>(rows.size());
            for (T row : rows) {
                binary.add(ebcdicFormatter.apply(row));
            }
            FixedWidthFileIO.writeBinaryRecords(targetFile, binary);
        } else {
            List<String> lines = new ArrayList<>(rows.size());
            for (T row : rows) {
                lines.add(asciiFormatter.apply(row));
            }
            FixedWidthFileIO.writeAsciiLines(targetFile, lines);
        }
    }

    private static void requireRepo(Object repo, String name) {
        if (repo == null) {
            throw new IllegalStateException(name + " is required for PostgreSQL REPRO operations");
        }
    }
}
