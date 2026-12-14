package com.carddemo.batch.migration;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.codec.ExportRecordCodec;
import com.carddemo.data.codec.ExportRecordCodec.ExportRecord;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

/**
 * CBEXPORT: writes customers (C), accounts (A), card xrefs (X), transactions (T) and cards (D), each
 * in primary-key order, as 500-byte EBCDIC {@code CVEXPORT} records with one export timestamp and a
 * sequence number starting at 1.
 */
@Service
public class CbexportService {

    private static final Logger log = LoggerFactory.getLogger(CbexportService.class);
    static final int PAGE_SIZE = 1000;

    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final CardXrefRepository cardXrefRepository;
    private final TransactionRepository transactionRepository;
    private final CardRepository cardRepository;
    private final CardDemoClock clock;

    public CbexportService(CustomerRepository customerRepository,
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

    @Transactional(readOnly = true)
    public ExportResult export(Path exportFile) throws IOException {
        String timestamp = MigrationRecordFormats.exportTimestamp(clock);
        log.info("CBEXPORT: Starting Customer Data Export, timestamp {}", timestamp);
        Path parent = exportFile.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        SequenceCounter seq = new SequenceCounter();
        String branch = MigrationRecordFormats.BRANCH_ID;
        String region = MigrationRecordFormats.REGION_CODE;
        long customers;
        long accounts;
        long xrefs;
        long transactions;
        long cards;
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(exportFile))) {
            customers = exportAll(customerRepository, Sort.by("custId"), out,
                    c -> ExportRecord.ofCustomer(timestamp, seq.next(), branch, region, c));
            log.info("CBEXPORT: Customers exported: {}", customers);
            accounts = exportAll(accountRepository, Sort.by("acctId"), out,
                    a -> ExportRecord.ofAccount(timestamp, seq.next(), branch, region, a));
            log.info("CBEXPORT: Accounts exported: {}", accounts);
            xrefs = exportAll(cardXrefRepository, Sort.by("cardNum"), out,
                    x -> ExportRecord.ofCardXref(timestamp, seq.next(), branch, region, x));
            log.info("CBEXPORT: Cross-references exported: {}", xrefs);
            transactions = exportAll(transactionRepository, Sort.by("tranId"), out,
                    t -> ExportRecord.ofTransaction(timestamp, seq.next(), branch, region, t));
            log.info("CBEXPORT: Transactions exported: {}", transactions);
            cards = exportAll(cardRepository, Sort.by("cardNum"), out,
                    d -> ExportRecord.ofCard(timestamp, seq.next(), branch, region, d));
            log.info("CBEXPORT: Cards exported: {}", cards);
        }
        ExportResult result = new ExportResult(exportFile, timestamp, customers, accounts, xrefs, transactions, cards);
        log.info("CBEXPORT: Export completed, Total Records Exported: {}", result.totalExported());
        return result;
    }

    private static <T, ID> long exportAll(JpaRepository<T, ID> repository, Sort sort, OutputStream out,
                                          Function<T, ExportRecord> mapper) throws IOException {
        long count = 0;
        int pageNumber = 0;
        Page<T> page;
        do {
            page = repository.findAll(PageRequest.of(pageNumber++, PAGE_SIZE, sort));
            for (T entity : page) {
                out.write(ExportRecordCodec.formatEbcdic(mapper.apply(entity)));
                count++;
            }
        } while (page.hasNext());
        return count;
    }

    /** WS-SEQUENCE-COUNTER PIC 9(09): ADD 1 before every record. */
    private static final class SequenceCounter {
        private long value;

        long next() {
            if (value >= MigrationRecordFormats.MAX_SEQUENCE_NUM) {
                throw new IllegalStateException("CBEXPORT sequence number exceeds PIC 9(09)");
            }
            return ++value;
        }
    }
}
