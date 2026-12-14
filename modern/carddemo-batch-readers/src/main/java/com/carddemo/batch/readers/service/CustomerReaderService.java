package com.carddemo.batch.readers.service;

import com.carddemo.batch.readers.io.FixedWidthFileIO;
import com.carddemo.batch.readers.model.CustomerDumpResult;
import com.carddemo.batch.readers.model.DataSourceMode;
import com.carddemo.data.codec.CustomerRecordCodec;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.repository.CustomerRepository;
import org.springframework.data.domain.Sort;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Migrated {@code CBCUS01C.cbl} ({@code READCUST.jcl}): reads and prints {@code CUSTDAT}
 * from PostgreSQL or a fixed-width ASCII/EBCDIC file.
 */
@Service
public class CustomerReaderService {

    public static final String START_BANNER = "START OF EXECUTION OF PROGRAM CBCUS01C";
    public static final String END_BANNER = "END OF EXECUTION OF PROGRAM CBCUS01C";

    private final CustomerRepository customerRepository;

    public CustomerReaderService(@Nullable CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    public CustomerDumpResult readAndDump(DataSourceMode mode, Path inputFile, Path outputFile) throws IOException {
        List<CustomerEntity> customers = loadCustomers(mode, inputFile);
        List<String> displayLines = new ArrayList<>(customers.size() + 2);
        displayLines.add(START_BANNER);
        for (CustomerEntity cust : customers) {
            displayLines.add(CustomerRecordCodec.formatAscii(cust));
        }
        displayLines.add(END_BANNER);

        if (outputFile != null) {
            FixedWidthFileIO.writeAsciiLines(outputFile, displayLines);
        }
        return new CustomerDumpResult(customers.size(), displayLines, outputFile);
    }

    public List<CustomerEntity> loadCustomers(DataSourceMode mode, Path inputFile) throws IOException {
        return switch (mode) {
            case POSTGRES -> {
                if (customerRepository == null) {
                    throw new IllegalStateException("CustomerRepository is required for POSTGRES mode");
                }
                yield customerRepository.findAll(Sort.by(Sort.Direction.ASC, "custId"));
            }
            case ASCII_FILE -> {
                if (inputFile == null) {
                    throw new IllegalArgumentException("inputFile is required for ASCII_FILE mode");
                }
                yield FixedWidthFileIO.readAsciiLines(inputFile, CustomerRecordCodec::parseAscii);
            }
            case EBCDIC_FILE -> {
                if (inputFile == null) {
                    throw new IllegalArgumentException("inputFile is required for EBCDIC_FILE mode");
                }
                yield FixedWidthFileIO.readEbcdicRecords(
                        inputFile, CustomerRecordCodec.RECORD_LENGTH, CustomerRecordCodec::parseEbcdic);
            }
        };
    }
}
