package com.carddemo.batch.readers.service;

import com.carddemo.batch.readers.io.FixedWidthFileIO;
import com.carddemo.batch.readers.model.CardXrefDumpResult;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.repository.CardXrefRepository;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Migrated {@code CBACT03C.cbl} ({@code READXREF.jcl}): reads and prints {@code CARDXREF}
 * from PostgreSQL or a fixed-width ASCII/EBCDIC file.
 */
@Service
public class CardXrefReaderService {

    public static final String START_BANNER = "START OF EXECUTION OF PROGRAM CBACT03C";
    public static final String END_BANNER = "END OF EXECUTION OF PROGRAM CBACT03C";

    private final CardXrefRepository cardXrefRepository;

    public CardXrefReaderService(@Nullable CardXrefRepository cardXrefRepository) {
        this.cardXrefRepository = cardXrefRepository;
    }

    public CardXrefDumpResult readAndDump(DataSourceMode mode, Path inputFile, Path outputFile) throws IOException {
        List<CardXrefEntity> xrefs = loadCardXrefs(mode, inputFile);
        List<String> displayLines = new ArrayList<>(xrefs.size() + 2);
        displayLines.add(START_BANNER);
        for (CardXrefEntity xref : xrefs) {
            displayLines.add(CardXrefRecordCodec.formatAscii(xref));
        }
        displayLines.add(END_BANNER);

        if (outputFile != null) {
            FixedWidthFileIO.writeAsciiLines(outputFile, displayLines);
        }
        return new CardXrefDumpResult(xrefs.size(), displayLines, outputFile);
    }

    public List<CardXrefEntity> loadCardXrefs(DataSourceMode mode, Path inputFile) throws IOException {
        return switch (mode) {
            case POSTGRES -> {
                if (cardXrefRepository == null) {
                    throw new IllegalStateException("CardXrefRepository is required for POSTGRES mode");
                }
                yield cardXrefRepository.findAllByOrderByCardNumAsc();
            }
            case ASCII_FILE -> {
                if (inputFile == null) {
                    throw new IllegalArgumentException("inputFile is required for ASCII_FILE mode");
                }
                yield FixedWidthFileIO.readAsciiLines(inputFile, CardXrefRecordCodec::parseAscii);
            }
            case EBCDIC_FILE -> {
                if (inputFile == null) {
                    throw new IllegalArgumentException("inputFile is required for EBCDIC_FILE mode");
                }
                yield FixedWidthFileIO.readEbcdicRecords(
                        inputFile, CardXrefRecordCodec.RECORD_LENGTH, CardXrefRecordCodec::parseEbcdic);
            }
        };
    }
}
