package com.carddemo.batch.migration;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.BinaryCompCodec;
import com.carddemo.data.codec.CardRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.CustomerRecordCodec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.ExportRecordCodec;
import com.carddemo.data.codec.ExportRecordCodec.ExportRecord;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CBIMPORT: reads a multi-record {@code CVEXPORT} file, dispatches on EXPORT-REC-TYPE and upserts the
 * customers, accounts, card xrefs, transactions and cards into PostgreSQL. Unknown record types,
 * truncated or undecodable records, blank keys and xref/card rows whose parent account or customer is
 * neither in the file nor in the database are written to the 132-byte error file and skipped.
 * Records are upserted by primary key (last occurrence wins), so re-importing a file is idempotent.
 * LOW-VALUES in alphanumeric fields are normalized to spaces (see {@link LowValuesNormalizer}).
 * When an output directory is supplied, the normalized CUSTOUT/ACCTOUT/XREFOUT/TRNXOUT/CARDOUT files
 * of the legacy job are also written.
 */
@Service
public class CbimportService {

    public static final String CUSTOMER_OUTPUT = "CUSTDATA.IMPORT";
    public static final String ACCOUNT_OUTPUT = "ACCTDATA.IMPORT";
    public static final String XREF_OUTPUT = "CARDXREF.IMPORT";
    public static final String TRANSACTION_OUTPUT = "TRANSACT.IMPORT";
    public static final String CARD_OUTPUT = "CARDDATA.IMPORT";

    public static final String MSG_UNKNOWN_TYPE = "Unknown record type encountered";
    public static final String MSG_TRUNCATED = "Truncated record: expected 500 bytes";
    public static final String MSG_INVALID_DATA = "Invalid record data";
    public static final String MSG_BLANK_KEY = "Missing record key";
    public static final String MSG_XREF_NO_CUSTOMER = "Xref customer not found";
    public static final String MSG_XREF_NO_ACCOUNT = "Xref account not found";
    public static final String MSG_CARD_NO_ACCOUNT = "Card account not found";

    private static final Logger log = LoggerFactory.getLogger(CbimportService.class);

    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final CardXrefRepository cardXrefRepository;
    private final TransactionRepository transactionRepository;
    private final CardRepository cardRepository;
    private final CardDemoClock clock;

    public CbimportService(CustomerRepository customerRepository,
                           AccountRepository accountRepository,
                           CardXrefRepository cardXrefRepository,
                           TransactionRepository transactionRepository,
                           CardRepository cardRepository,
                           CardDemoClock clock) {
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.cardXrefRepository = cardXrefRepository;
        this.transactionRepository = transactionRepository;
        this.cardRepository = cardRepository;
        this.clock = clock;
    }

    @Transactional(rollbackFor = Exception.class)
    public ImportResult importFile(Path importFile, Path errorFile) throws IOException {
        return importFile(importFile, errorFile, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public ImportResult importFile(Path importFile, Path errorFile, Path outputDir) throws IOException {
        log.info("CBIMPORT: Starting Customer Data Import from {}", importFile);
        Batch batch = new Batch();
        try (InputStream in = new BufferedInputStream(Files.newInputStream(importFile));
             NormalizedOutputs outputs = NormalizedOutputs.open(outputDir)) {
            byte[] record;
            while ((record = in.readNBytes(ExportRecordCodec.RECORD_LENGTH)).length > 0) {
                batch.totalRead++;
                ExportRecord parsed = parse(record, batch);
                if (parsed != null) {
                    batch.accept(parsed);
                    outputs.write(parsed);
                }
            }
        }
        validateReferences(batch);
        persist(batch);
        writeErrorFile(errorFile, batch.rejections);

        ImportResult result = new ImportResult(importFile, errorFile, batch.totalRead,
                batch.customers.size(), batch.accounts.size(), batch.xrefs.size(),
                batch.transactions.size(), batch.cards.size(), batch.unknownTypes, batch.lowValueFields,
                batch.rejections);
        log.info("CBIMPORT: Import completed. Records read {}, customers {}, accounts {}, xrefs {}, "
                        + "transactions {}, cards {}, errors {}, unknown types {}, LOW-VALUES fields normalized {}",
                result.totalRecordsRead(), result.customersImported(), result.accountsImported(),
                result.xrefsImported(), result.transactionsImported(), result.cardsImported(),
                result.errorsWritten(), result.unknownRecordTypes(), result.lowValueFieldsNormalized());
        return result;
    }

    private ExportRecord parse(byte[] record, Batch batch) {
        String recType = record.length >= 1 ? EbcdicCodec.decode(record, 0, 1) : " ";
        long sequence = record.length >= 31 ? BinaryCompCodec.decodeUnsigned(record, 27, 4) : 0L;
        if (record.length < ExportRecordCodec.RECORD_LENGTH) {
            batch.reject(recType, sequence, MSG_TRUNCATED);
            return null;
        }
        if (!isKnownType(recType)) {
            batch.unknownTypes++;
            batch.reject(recType, sequence, MSG_UNKNOWN_TYPE);
            return null;
        }
        ExportRecord parsed;
        try {
            parsed = ExportRecordCodec.parseEbcdic(record);
        } catch (RuntimeException e) {
            log.warn("CBIMPORT: record {} type {} seq {} rejected: {}", batch.totalRead, recType, sequence,
                    e.getMessage());
            batch.reject(recType, sequence, MSG_INVALID_DATA);
            return null;
        }
        if (hasBlankKey(parsed)) {
            batch.reject(recType, sequence, MSG_BLANK_KEY);
            return null;
        }
        int normalized = LowValuesNormalizer.normalize(entityOf(parsed));
        if (normalized > 0) {
            batch.lowValueFields += normalized;
            log.warn("CBIMPORT: record {} type {} seq {}: {} LOW-VALUES field(s) normalized to spaces",
                    batch.totalRead, recType, sequence, normalized);
        }
        return parsed;
    }

    private static boolean isKnownType(String recType) {
        return switch (recType) {
            case ExportRecordCodec.TYPE_CUSTOMER, ExportRecordCodec.TYPE_ACCOUNT, ExportRecordCodec.TYPE_CARD_XREF,
                 ExportRecordCodec.TYPE_TRANSACTION, ExportRecordCodec.TYPE_CARD -> true;
            default -> false;
        };
    }

    private static boolean hasBlankKey(ExportRecord r) {
        return switch (r.recType()) {
            case ExportRecordCodec.TYPE_CUSTOMER -> r.customer().getCustId() == null;
            case ExportRecordCodec.TYPE_ACCOUNT -> r.account().getAcctId() == null;
            case ExportRecordCodec.TYPE_CARD_XREF -> isBlank(r.cardXref().getCardNum());
            case ExportRecordCodec.TYPE_TRANSACTION -> isBlank(r.transaction().getTranId());
            case ExportRecordCodec.TYPE_CARD -> isBlank(r.card().getCardNum());
            default -> true;
        };
    }

    static Object entityOf(ExportRecord r) {
        return switch (r.recType()) {
            case ExportRecordCodec.TYPE_CUSTOMER -> r.customer();
            case ExportRecordCodec.TYPE_ACCOUNT -> r.account();
            case ExportRecordCodec.TYPE_CARD_XREF -> r.cardXref();
            case ExportRecordCodec.TYPE_TRANSACTION -> r.transaction();
            case ExportRecordCodec.TYPE_CARD -> r.card();
            default -> throw new IllegalStateException("Unexpected record type " + r.recType());
        };
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private void validateReferences(Batch batch) {
        batch.xrefs.values().removeIf(entry -> {
            CardXrefEntity x = entry.entity();
            if (!customerKnown(batch, x.getCustId())) {
                batch.rejectEntry(entry, MSG_XREF_NO_CUSTOMER);
                return true;
            }
            if (!accountKnown(batch, x.getAcctId())) {
                batch.rejectEntry(entry, MSG_XREF_NO_ACCOUNT);
                return true;
            }
            return false;
        });
        batch.cards.values().removeIf(entry -> {
            if (!accountKnown(batch, entry.entity().getAcctId())) {
                batch.rejectEntry(entry, MSG_CARD_NO_ACCOUNT);
                return true;
            }
            return false;
        });
    }

    private boolean customerKnown(Batch batch, Long custId) {
        return custId != null && (batch.customers.containsKey(custId) || customerRepository.existsById(custId));
    }

    private boolean accountKnown(Batch batch, Long acctId) {
        return acctId != null && (batch.accounts.containsKey(acctId) || accountRepository.existsById(acctId));
    }

    private void persist(Batch batch) {
        customerRepository.saveAll(entities(batch.customers));
        accountRepository.saveAll(entities(batch.accounts));
        customerRepository.flush();
        cardXrefRepository.saveAll(entities(batch.xrefs));
        cardRepository.saveAll(entities(batch.cards));
        transactionRepository.saveAll(entities(batch.transactions));
        transactionRepository.flush();
    }

    private static <T> List<T> entities(Map<?, Entry<T>> map) {
        return map.values().stream().map(Entry::entity).toList();
    }

    private void writeErrorFile(Path errorFile, List<ImportRejection> rejections) throws IOException {
        if (errorFile == null) {
            return;
        }
        createParent(errorFile);
        String timestamp = MigrationRecordFormats.cobolCurrentDate(clock);
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(errorFile))) {
            for (ImportRejection r : rejections) {
                out.write(MigrationRecordFormats.formatErrorRecordEbcdic(
                        timestamp, r.recordType(), r.sequenceNum(), r.message()));
            }
        }
    }

    private static void createParent(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }

    private record Entry<T>(long recordNumber, String recType, long sequenceNum, T entity) {
    }

    private static final class Batch {
        long totalRead;
        long unknownTypes;
        long lowValueFields;
        final List<ImportRejection> rejections = new ArrayList<>();
        final Map<Long, Entry<CustomerEntity>> customers = new LinkedHashMap<>();
        final Map<Long, Entry<AccountEntity>> accounts = new LinkedHashMap<>();
        final Map<String, Entry<CardXrefEntity>> xrefs = new LinkedHashMap<>();
        final Map<String, Entry<TransactionEntity>> transactions = new LinkedHashMap<>();
        final Map<String, Entry<CardEntity>> cards = new LinkedHashMap<>();

        void accept(ExportRecord r) {
            long n = totalRead;
            switch (r.recType()) {
                case ExportRecordCodec.TYPE_CUSTOMER -> customers.put(r.customer().getCustId(),
                        new Entry<>(n, r.recType(), r.sequenceNum(), r.customer()));
                case ExportRecordCodec.TYPE_ACCOUNT -> accounts.put(r.account().getAcctId(),
                        new Entry<>(n, r.recType(), r.sequenceNum(), r.account()));
                case ExportRecordCodec.TYPE_CARD_XREF -> xrefs.put(r.cardXref().getCardNum(),
                        new Entry<>(n, r.recType(), r.sequenceNum(), r.cardXref()));
                case ExportRecordCodec.TYPE_TRANSACTION -> transactions.put(r.transaction().getTranId(),
                        new Entry<>(n, r.recType(), r.sequenceNum(), r.transaction()));
                case ExportRecordCodec.TYPE_CARD -> cards.put(r.card().getCardNum(),
                        new Entry<>(n, r.recType(), r.sequenceNum(), r.card()));
                default -> throw new IllegalStateException("Unexpected record type " + r.recType());
            }
        }

        void reject(String recType, long sequenceNum, String message) {
            rejections.add(new ImportRejection(totalRead, recType, sequenceNum, message));
        }

        void rejectEntry(Entry<?> entry, String message) {
            rejections.add(new ImportRejection(entry.recordNumber(), entry.recType(), entry.sequenceNum(), message));
            rejections.sort(Comparator.comparingLong(ImportRejection::recordNumber));
        }
    }

    /** CUSTOUT/ACCTOUT/XREFOUT/TRNXOUT/CARDOUT: every valid record, in file order, in its VSAM layout. */
    private static final class NormalizedOutputs implements AutoCloseable {
        private final Map<String, OutputStream> streams;

        private NormalizedOutputs(Map<String, OutputStream> streams) {
            this.streams = streams;
        }

        static NormalizedOutputs open(Path outputDir) throws IOException {
            Map<String, OutputStream> streams = new LinkedHashMap<>();
            if (outputDir != null) {
                Files.createDirectories(outputDir);
                streams.put(ExportRecordCodec.TYPE_CUSTOMER, open(outputDir, CUSTOMER_OUTPUT));
                streams.put(ExportRecordCodec.TYPE_ACCOUNT, open(outputDir, ACCOUNT_OUTPUT));
                streams.put(ExportRecordCodec.TYPE_CARD_XREF, open(outputDir, XREF_OUTPUT));
                streams.put(ExportRecordCodec.TYPE_TRANSACTION, open(outputDir, TRANSACTION_OUTPUT));
                streams.put(ExportRecordCodec.TYPE_CARD, open(outputDir, CARD_OUTPUT));
            }
            return new NormalizedOutputs(streams);
        }

        private static OutputStream open(Path dir, String name) throws IOException {
            return new BufferedOutputStream(Files.newOutputStream(dir.resolve(name)));
        }

        void write(ExportRecord r) throws IOException {
            OutputStream out = streams.get(r.recType());
            if (out == null) {
                return;
            }
            out.write(switch (r.recType()) {
                case ExportRecordCodec.TYPE_CUSTOMER -> CustomerRecordCodec.formatEbcdic(r.customer());
                case ExportRecordCodec.TYPE_ACCOUNT -> AccountRecordCodec.formatEbcdic(r.account());
                case ExportRecordCodec.TYPE_CARD_XREF -> CardXrefRecordCodec.formatEbcdic(r.cardXref());
                case ExportRecordCodec.TYPE_TRANSACTION -> TransactionRecordCodec.formatEbcdic(r.transaction());
                case ExportRecordCodec.TYPE_CARD -> CardRecordCodec.formatEbcdic(r.card());
                default -> throw new IllegalStateException("Unexpected record type " + r.recType());
            });
        }

        @Override
        public void close() throws IOException {
            IOException failure = null;
            for (OutputStream out : streams.values()) {
                try {
                    out.close();
                } catch (IOException e) {
                    if (failure == null) {
                        failure = e;
                    } else {
                        failure.addSuppressed(e);
                    }
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }
}
