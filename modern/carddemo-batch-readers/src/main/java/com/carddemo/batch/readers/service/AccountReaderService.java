package com.carddemo.batch.readers.service;

import com.carddemo.batch.readers.io.Cbact01cRecordFormatter;
import com.carddemo.batch.readers.io.FixedWidthFileIO;
import com.carddemo.batch.readers.model.AccountDumpResult;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.repository.AccountRepository;
import org.springframework.data.domain.Sort;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Migrated {@code CBACT01C.cbl} ({@code READACCT.jcl}): reads {@code ACCTDAT} from PostgreSQL
 * or a fixed-width ASCII/EBCDIC file, formats display output, and optionally writes {@code OUTFILE}
 * (107-byte FB with COMP-3 debit), {@code ARRYFILE} (110-byte FB with 5-slot balance array),
 * and {@code VBRCFILE} (variable-length REC1/REC2 records).
 */
@Service
public class AccountReaderService {

    public static final String START_BANNER = "START OF EXECUTION OF PROGRAM CBACT01C";
    public static final String END_BANNER = "END OF EXECUTION OF PROGRAM CBACT01C";

    private final AccountRepository accountRepository;

    public AccountReaderService(@Nullable AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    public AccountDumpResult readAndDump(
            DataSourceMode mode,
            Path inputFile,
            Path outFile,
            Path arryFile,
            Path vbrcFile,
            Path displayReportFile,
            boolean ebcdicOutput) throws IOException {

        List<AccountEntity> accounts = loadAccounts(mode, inputFile);
        List<String> displayLines = new ArrayList<>();
        displayLines.add(START_BANNER);

        List<byte[]> outRecords = outFile != null ? new ArrayList<>(accounts.size()) : null;
        List<byte[]> arryRecords = arryFile != null ? new ArrayList<>(accounts.size()) : null;
        List<byte[]> vbrcBinaryRecords = (vbrcFile != null && ebcdicOutput) ? new ArrayList<>(accounts.size() * 2) : null;
        List<String> vbrcAsciiRecords = (vbrcFile != null && !ebcdicOutput) ? new ArrayList<>(accounts.size() * 2) : null;

        int vbrcCount = 0;
        for (AccountEntity acct : accounts) {
            displayLines.addAll(Cbact01cRecordFormatter.formatDisplayLines(acct));

            if (outRecords != null) {
                outRecords.add(Cbact01cRecordFormatter.formatOutFileRecord(acct, ebcdicOutput));
            }
            if (arryRecords != null) {
                arryRecords.add(Cbact01cRecordFormatter.formatArryFileRecord(acct, ebcdicOutput));
            }
            if (vbrcFile != null) {
                String rec1 = Cbact01cRecordFormatter.formatVbrcRec1(acct);
                String rec2 = Cbact01cRecordFormatter.formatVbrcRec2(acct);
                if (ebcdicOutput) {
                    vbrcBinaryRecords.add(Cbact01cRecordFormatter.wrapIbmRdw(EbcdicCodec.encodeFixed(rec1, Cbact01cRecordFormatter.VBRC_REC1_LENGTH)));
                    vbrcBinaryRecords.add(Cbact01cRecordFormatter.wrapIbmRdw(EbcdicCodec.encodeFixed(rec2, Cbact01cRecordFormatter.VBRC_REC2_LENGTH)));
                } else {
                    vbrcAsciiRecords.add(rec1);
                    vbrcAsciiRecords.add(rec2);
                }
                vbrcCount += 2;
            }
        }

        displayLines.add(END_BANNER);

        if (outFile != null) {
            FixedWidthFileIO.writeBinaryRecords(outFile, outRecords);
        }
        if (arryFile != null) {
            FixedWidthFileIO.writeBinaryRecords(arryFile, arryRecords);
        }
        if (vbrcFile != null) {
            if (ebcdicOutput) {
                FixedWidthFileIO.writeBinaryRecords(vbrcFile, vbrcBinaryRecords);
            } else {
                FixedWidthFileIO.writeAsciiLines(vbrcFile, vbrcAsciiRecords);
            }
        }
        if (displayReportFile != null) {
            FixedWidthFileIO.writeAsciiLines(displayReportFile, displayLines);
        }

        return new AccountDumpResult(accounts.size(), displayLines, outFile, arryFile, vbrcFile, vbrcCount);
    }

    public List<AccountEntity> loadAccounts(DataSourceMode mode, Path inputFile) throws IOException {
        return switch (mode) {
            case POSTGRES -> {
                if (accountRepository == null) {
                    throw new IllegalStateException("AccountRepository is required for POSTGRES mode");
                }
                yield accountRepository.findAll(Sort.by(Sort.Direction.ASC, "acctId"));
            }
            case ASCII_FILE -> {
                requireInputFile(inputFile, mode);
                yield FixedWidthFileIO.readAsciiLines(inputFile, AccountRecordCodec::parseAscii);
            }
            case EBCDIC_FILE -> {
                requireInputFile(inputFile, mode);
                yield FixedWidthFileIO.readEbcdicRecords(
                        inputFile, AccountRecordCodec.RECORD_LENGTH, AccountRecordCodec::parseEbcdic);
            }
        };
    }

    private static void requireInputFile(Path inputFile, DataSourceMode mode) {
        if (inputFile == null) {
            throw new IllegalArgumentException("inputFile is required for mode " + mode);
        }
    }
}
