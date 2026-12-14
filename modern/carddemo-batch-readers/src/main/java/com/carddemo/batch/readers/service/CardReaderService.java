package com.carddemo.batch.readers.service;

import com.carddemo.batch.readers.io.FixedWidthFileIO;
import com.carddemo.batch.readers.model.CardDumpResult;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.data.codec.CardRecordCodec;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.repository.CardRepository;
import org.springframework.data.domain.Sort;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Migrated {@code CBACT02C.cbl} ({@code READCARD.jcl}): reads and prints {@code CARDDAT}
 * from PostgreSQL or a fixed-width ASCII/EBCDIC file.
 */
@Service
public class CardReaderService {

    public static final String START_BANNER = "START OF EXECUTION OF PROGRAM CBACT02C";
    public static final String END_BANNER = "END OF EXECUTION OF PROGRAM CBACT02C";

    private final CardRepository cardRepository;

    public CardReaderService(@Nullable CardRepository cardRepository) {
        this.cardRepository = cardRepository;
    }

    public CardDumpResult readAndDump(DataSourceMode mode, Path inputFile, Path outputFile) throws IOException {
        List<CardEntity> cards = loadCards(mode, inputFile);
        List<String> displayLines = new ArrayList<>(cards.size() + 2);
        displayLines.add(START_BANNER);
        for (CardEntity card : cards) {
            displayLines.add(CardRecordCodec.formatAscii(card));
        }
        displayLines.add(END_BANNER);

        if (outputFile != null) {
            FixedWidthFileIO.writeAsciiLines(outputFile, displayLines);
        }
        return new CardDumpResult(cards.size(), displayLines, outputFile);
    }

    public List<CardEntity> loadCards(DataSourceMode mode, Path inputFile) throws IOException {
        return switch (mode) {
            case POSTGRES -> {
                if (cardRepository == null) {
                    throw new IllegalStateException("CardRepository is required for POSTGRES mode");
                }
                yield cardRepository.findAll(Sort.by(Sort.Direction.ASC, "cardNum"));
            }
            case ASCII_FILE -> {
                if (inputFile == null) {
                    throw new IllegalArgumentException("inputFile is required for ASCII_FILE mode");
                }
                yield FixedWidthFileIO.readAsciiLines(inputFile, CardRecordCodec::parseAscii);
            }
            case EBCDIC_FILE -> {
                if (inputFile == null) {
                    throw new IllegalArgumentException("inputFile is required for EBCDIC_FILE mode");
                }
                yield FixedWidthFileIO.readEbcdicRecords(
                        inputFile, CardRecordCodec.RECORD_LENGTH, CardRecordCodec::parseEbcdic);
            }
        };
    }
}
