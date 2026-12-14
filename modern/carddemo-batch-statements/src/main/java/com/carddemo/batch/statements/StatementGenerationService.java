package com.carddemo.batch.statements;

import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Account statement generation batch service ported from {@code CBSTM03A.CBL} + {@code CBSTM03B.CBL}
 * ({@code CREASTMT.JCL}) and optional PDF rendering ({@code TXT2PDF1.JCL}).
 *
 * <p>Intentionally lifts the COBOL {@code WS-CARD-TBL OCCURS 51 TIMES} and
 * {@code WS-TRAN-TBL OCCURS 10 TIMES} fixed-table overflow limits by using dynamic
 * collections grouped by card number and sorted by {@code (card_num ASC, tran_id ASC)}.</p>
 */
@Service
public class StatementGenerationService {

    private final CardXrefRepository cardXrefRepository;
    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;

    public StatementGenerationService(
            CardXrefRepository cardXrefRepository,
            CustomerRepository customerRepository,
            AccountRepository accountRepository,
            TransactionRepository transactionRepository
    ) {
        this.cardXrefRepository = Objects.requireNonNull(cardXrefRepository);
        this.customerRepository = Objects.requireNonNull(customerRepository);
        this.accountRepository = Objects.requireNonNull(accountRepository);
        this.transactionRepository = Objects.requireNonNull(transactionRepository);
    }

    @Transactional(readOnly = true)
    public StatementGenerationResult generateStatements() {
        return generateStatements(null, null, null, false);
    }

    @Transactional(readOnly = true)
    public StatementGenerationResult generateStatements(boolean generatePdf) {
        return generateStatements(null, null, null, generatePdf);
    }

    @Transactional(readOnly = true)
    public StatementGenerationResult generateStatements(
            Path textOutputPath,
            Path htmlOutputPath,
            Path pdfOutputPath,
            boolean generatePdf
    ) {
        Map<String, List<TransactionEntity>> transactionsByCard = loadTransactionsByCard();
        List<CardXrefEntity> xrefs = cardXrefRepository.findAllByOrderByCardNumAsc();

        List<String> allTextLines = new ArrayList<>();
        List<String> allHtmlLines = new ArrayList<>();
        int transactionsPrinted = 0;

        for (CardXrefEntity xref : xrefs) {
            CustomerEntity customer = customerRepository.findById(xref.getCustId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Customer not found for cust_id=" + xref.getCustId()));
            AccountEntity account = accountRepository.findById(xref.getAcctId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Account not found for acct_id=" + xref.getAcctId()));

            List<TransactionEntity> cardTransactions =
                    transactionsByCard.getOrDefault(xref.getCardNum(), List.of());

            StatementFormatter.FormattedStatement formatted =
                    StatementFormatter.formatStatement(customer, account, cardTransactions);

            allTextLines.addAll(formatted.textLines());
            allHtmlLines.addAll(formatted.htmlLines());
            transactionsPrinted += cardTransactions.size();
        }

        if (textOutputPath != null) {
            writeLines(textOutputPath, allTextLines);
        }
        if (htmlOutputPath != null) {
            writeLines(htmlOutputPath, allHtmlLines);
        }

        byte[] pdfBytes = null;
        if (generatePdf || pdfOutputPath != null) {
            pdfBytes = pdfOutputPath != null
                    ? StatementPdfWriter.writeToFile(allTextLines, pdfOutputPath)
                    : StatementPdfWriter.render(allTextLines);
        }

        return new StatementGenerationResult(
                xrefs.size(),
                transactionsPrinted,
                allTextLines,
                allHtmlLines,
                pdfBytes,
                textOutputPath,
                htmlOutputPath,
                pdfOutputPath
        );
    }

    private Map<String, List<TransactionEntity>> loadTransactionsByCard() {
        List<TransactionEntity> allTransactions = transactionRepository.findAll();
        Map<String, List<TransactionEntity>> grouped = new HashMap<>();
        for (TransactionEntity tx : allTransactions) {
            grouped.computeIfAbsent(tx.getTranCardNum(), k -> new ArrayList<>()).add(tx);
        }
        Comparator<TransactionEntity> byTranId = Comparator.comparing(
                tx -> tx.getTranId() == null ? "" : tx.getTranId());
        for (List<TransactionEntity> list : grouped.values()) {
            list.sort(byTranId);
        }
        return grouped;
    }

    private void writeLines(Path outputPath, List<String> lines) {
        try {
            if (outputPath.getParent() != null) {
                Files.createDirectories(outputPath.getParent());
            }
            Files.write(outputPath, lines, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed writing statement output to " + outputPath, ex);
        }
    }
}
