package com.carddemo.batch.readers.service;

import com.carddemo.batch.readers.io.FixedWidthFileIO;
import com.carddemo.batch.readers.io.PrtcatblRecordFormatter;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.batch.readers.model.TranCatBalPrintResult;
import com.carddemo.data.codec.TransactionCategoryBalanceRecordCodec;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.repository.TransactionCategoryBalanceRepository;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Migrated {@code PRTCATBL.jcl}:
 * <ol>
 *     <li>{@code DELDEF} ({@code IEFBR14}): removes previous report file if present</li>
 *     <li>{@code STEP05R} ({@code PROC=REPROC}): optionally unloads {@code TCATBALF} to a 50-byte FB backup file</li>
 *     <li>{@code STEP10R} ({@code PGM=SORT}): sorts by {@code (acctId, tranTypeCd, tranCatCd)} and formats 40-byte
 *     {@code TCATBALF.REPT} lines using {@code EDIT=(TTTTTTTTT.TT)}</li>
 * </ol>
 */
@Service
public class PrintCategoryBalanceService {

    private final TransactionCategoryBalanceRepository repository;

    public PrintCategoryBalanceService(@Nullable TransactionCategoryBalanceRepository repository) {
        this.repository = repository;
    }

    public TranCatBalPrintResult printCategoryBalances(
            DataSourceMode mode,
            Path inputFile,
            Path backupFile,
            Path reportFile,
            boolean ebcdicBackup) throws IOException {

        if (reportFile != null) {
            Files.deleteIfExists(reportFile);
        }

        List<TransactionCategoryBalanceEntity> loaded = loadBalances(mode, inputFile);

        if (backupFile != null) {
            if (ebcdicBackup) {
                List<byte[]> binary = new ArrayList<>(loaded.size());
                for (TransactionCategoryBalanceEntity e : loaded) {
                    binary.add(TransactionCategoryBalanceRecordCodec.formatEbcdic(e));
                }
                FixedWidthFileIO.writeBinaryRecords(backupFile, binary);
            } else {
                List<String> lines = new ArrayList<>(loaded.size());
                for (TransactionCategoryBalanceEntity e : loaded) {
                    lines.add(TransactionCategoryBalanceRecordCodec.formatAscii(e));
                }
                FixedWidthFileIO.writeAsciiLines(backupFile, lines);
            }
        }

        List<TransactionCategoryBalanceEntity> sorted = new ArrayList<>(loaded);
        sorted.sort(PrtcatblRecordFormatter.SORT_COMPARATOR);

        List<String> reportLines = new ArrayList<>(sorted.size());
        for (TransactionCategoryBalanceEntity e : sorted) {
            reportLines.add(PrtcatblRecordFormatter.formatReportLine(e));
        }

        if (reportFile != null) {
            FixedWidthFileIO.writeAsciiLines(reportFile, reportLines);
        }

        return new TranCatBalPrintResult(loaded.size(), backupFile, reportFile, reportLines);
    }

    public List<TransactionCategoryBalanceEntity> loadBalances(DataSourceMode mode, Path inputFile) throws IOException {
        return switch (mode) {
            case POSTGRES -> {
                if (repository == null) {
                    throw new IllegalStateException("TransactionCategoryBalanceRepository is required for POSTGRES mode");
                }
                yield repository.findAllByOrderByAcctIdAscTranTypeCdAscTranCatCdAsc();
            }
            case ASCII_FILE -> {
                if (inputFile == null) {
                    throw new IllegalArgumentException("inputFile is required for ASCII_FILE mode");
                }
                yield FixedWidthFileIO.readAsciiLines(inputFile, TransactionCategoryBalanceRecordCodec::parseAscii);
            }
            case EBCDIC_FILE -> {
                if (inputFile == null) {
                    throw new IllegalArgumentException("inputFile is required for EBCDIC_FILE mode");
                }
                yield FixedWidthFileIO.readEbcdicRecords(
                        inputFile,
                        TransactionCategoryBalanceRecordCodec.RECORD_LENGTH,
                        TransactionCategoryBalanceRecordCodec::parseEbcdic);
            }
        };
    }
}
