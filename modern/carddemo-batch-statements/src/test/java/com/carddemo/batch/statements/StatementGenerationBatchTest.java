package com.carddemo.batch.statements;

import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@SpringBootTest(classes = BatchStatementsTestApplication.class)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true",
        "spring.batch.jdbc.initialize-schema=always",
        "spring.batch.job.enabled=false"
})
class StatementGenerationBatchTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private StatementGenerationService statementGenerationService;
    @Autowired private JobLauncher jobLauncher;
    @Autowired @Qualifier("creastmtJob") private Job creastmtJob;

    @Autowired private TransactionRepository transactionRepository;
    @Autowired private CardXrefRepository cardXrefRepository;
    @Autowired private AccountRepository accountRepository;
    @Autowired private CustomerRepository customerRepository;

    @BeforeEach
    void cleanTables() {
        transactionRepository.deleteAll();
        cardXrefRepository.deleteAll();
        accountRepository.deleteAll();
        customerRepository.deleteAll();
    }

    @Test
    void cobolNumericMasksMatchExpectedFormatting() {
        assertEquals("000000019.40 ", StatementFormatter.formatPic9_9v99Minus(new BigDecimal("19.40")));
        assertEquals("000000019.40-", StatementFormatter.formatPic9_9v99Minus(new BigDecimal("-19.40")));
        assertEquals("000000000.00 ", StatementFormatter.formatPic9_9v99Minus(BigDecimal.ZERO));

        assertEquals("       19.40 ", StatementFormatter.formatPicZ_9v99Minus(new BigDecimal("19.40")));
        assertEquals("       19.40-", StatementFormatter.formatPicZ_9v99Minus(new BigDecimal("-19.40")));
        assertEquals("         .00 ", StatementFormatter.formatPicZ_9v99Minus(BigDecimal.ZERO));
        assertEquals("         .50 ", StatementFormatter.formatPicZ_9v99Minus(new BigDecimal("0.50")));
    }

    @Test
    void creastmtJobGeneratesPlainTextHtmlAndPdfStatements(@TempDir Path tempDir) throws Exception {
        seedCustomerAccountCard(1L, "Immanuel", "Madeline", "Kessler",
                "618 Deshaun Route", "Apt. 802", "Altenwerthshire", "NC", "USA", "12546",
                274, "19.40", "4000000000000001");
        seedCustomerAccountCard(2L, "Enrico", "April", "Rosenbaum",
                "4917 Myrna Flats", "Apt. 453", "West Bernita", "IN", "USA", "22770",
                268, "-15.25", "4000000000000002");

        // Card 1 has 2 transactions (positive + negative refund)
        seedTx("2022071800000001", "4000000000000001", "Grocery Store Purchase", "42.75");
        seedTx("2022071800000002", "4000000000000001", "Partial Refund", "-10.25");
        // Card 2 has 0 transactions

        Path textFile = tempDir.resolve("STATEMNT.PS");
        Path htmlFile = tempDir.resolve("STATEMNT.HTML");
        Path pdfFile = tempDir.resolve("STATEMNT.PDF");

        JobParameters params = new JobParametersBuilder()
                .addString(BatchStatementsJobConfig.PARAM_TEXT_OUTPUT_PATH, textFile.toString())
                .addString(BatchStatementsJobConfig.PARAM_HTML_OUTPUT_PATH, htmlFile.toString())
                .addString(BatchStatementsJobConfig.PARAM_PDF_OUTPUT_PATH, pdfFile.toString())
                .addLong("runId", System.nanoTime())
                .toJobParameters();

        JobExecution execution = jobLauncher.run(creastmtJob, params);
        assertEquals(BatchStatus.COMPLETED, execution.getStatus());

        StepExecution step = execution.getStepExecutions().iterator().next();
        assertEquals(2, step.getExecutionContext().getInt("cardsProcessed"));
        assertEquals(2, step.getExecutionContext().getInt("transactionsPrinted"));
        assertTrue(step.getExecutionContext().getInt("pdfByteCount") > 200);

        List<String> textLines = Files.readAllLines(textFile);
        List<String> htmlLines = Files.readAllLines(htmlFile);

        // Every plain-text line must be exactly 80 chars, every HTML line 100 chars
        for (String line : textLines) {
            assertEquals(StatementFormatter.TEXT_LINE_WIDTH, line.length(), "Line width mismatch: " + line);
        }
        for (String line : htmlLines) {
            assertEquals(StatementFormatter.HTML_LINE_WIDTH, line.length(), "HTML line width mismatch: " + line);
        }

        String textJoined = String.join("\n", textLines);
        assertTrue(textJoined.contains("START OF STATEMENT"));
        assertTrue(textJoined.contains("Immanuel Madeline Kessler "));
        assertTrue(textJoined.contains("Account ID         :00000000001"));
        assertTrue(textJoined.contains("Current Balance    :000000019.40 "));
        assertTrue(textJoined.contains("FICO Score         :274"));
        assertTrue(textJoined.contains("Grocery Store Purchase"));
        assertTrue(textJoined.contains("$       32.50 ")); // 42.75 - 10.25
        assertTrue(textJoined.contains("Current Balance    :000000015.25-"));
        assertTrue(textJoined.contains("$         .00 ")); // Card 2 zero-tx total
        assertTrue(textJoined.contains("END OF STATEMENT"));

        String htmlJoined = String.join("\n", htmlLines);
        assertTrue(htmlJoined.contains("<!DOCTYPE html>"));
        assertTrue(htmlJoined.contains("<h3>Statement for Account Number: 00000000001         </h3>"));
        assertTrue(htmlJoined.contains("<p>Current Balance    : 000000015.25-</p>"));
        assertTrue(htmlJoined.contains("<h3>End of Statement</h3>"));

        // Verify valid PDF output (TXT2PDF1)
        byte[] pdfBytes = Files.readAllBytes(pdfFile);
        String pdfHeader = new String(pdfBytes, 0, Math.min(pdfBytes.length, 16), StandardCharsets.US_ASCII);
        String pdfText = new String(pdfBytes, StandardCharsets.ISO_8859_1);
        assertTrue(pdfHeader.startsWith("%PDF-1.4"));
        assertTrue(pdfText.contains("/BaseFont /Courier"));
        assertTrue(pdfText.contains("/Count 2")); // 2 statements -> 2 pages
        assertTrue(pdfText.trim().endsWith("%%EOF"));
    }

    @Test
    void liftsCobol51CardAnd10TransactionsPerCardOverflowLimits() {
        // COBOL CBSTM03A has WS-CARD-TBL OCCURS 51 TIMES and WS-TRAN-TBL OCCURS 10 TIMES.
        // Seed 60 cards (> 51), with card #55 having 15 transactions (> 10).
        int totalCards = 60;
        int heavyCardIndex = 55;
        int heavyCardTxCount = 15;

        for (int i = 1; i <= totalCards; i++) {
            String cardNum = String.format("500000000000%04d", i);
            seedCustomerAccountCard(i, "First" + i, "Mid", "Last" + i,
                    i + " Main St", "", "City" + i, "NY", "USA", "10001",
                    700, "100.00", cardNum);

            int txCount = (i == heavyCardIndex) ? heavyCardTxCount : 1;
            for (int t = 1; t <= txCount; t++) {
                String tranId = String.format("20220718%04d%04d", i, t);
                seedTx(tranId, cardNum, "Tx #" + t + " for card " + i, "10.00");
            }
        }

        StatementGenerationResult result = statementGenerationService.generateStatements(true);
        assertEquals(totalCards, result.cardsProcessed());
        assertEquals((totalCards - 1) + heavyCardTxCount, result.transactionsPrinted());

        long startMarkers = result.textLines().stream()
                .filter(l -> l.contains("START OF STATEMENT"))
                .count();
        long endMarkers = result.textLines().stream()
                .filter(l -> l.contains("END OF STATEMENT"))
                .count();
        assertEquals(totalCards, startMarkers);
        assertEquals(totalCards, endMarkers);

        String text = result.textContent();
        // Verify card #60 (> 51) is present
        assertTrue(text.contains("Account ID         :00000000060"));
        // Verify all 15 transactions on card #55 (> 10) are present and total is 150.00
        assertTrue(text.contains("Tx #15 for card 55"));
        assertTrue(text.contains("Total EXP:" + " ".repeat(56) + "$      150.00 "));

        assertNotNull(result.pdfBytes());
        assertTrue(new String(result.pdfBytes(), StandardCharsets.ISO_8859_1).contains("/Count " + totalCards));
    }

    private void seedCustomerAccountCard(
            long id,
            String first,
            String middle,
            String last,
            String addr1,
            String addr2,
            String addr3,
            String state,
            String country,
            String zip,
            int fico,
            String currBal,
            String cardNum
    ) {
        CustomerEntity cust = new CustomerEntity();
        cust.setCustId(id);
        cust.setFirstName(first);
        cust.setMiddleName(middle);
        cust.setLastName(last);
        cust.setAddrLine1(addr1);
        cust.setAddrLine2(addr2);
        cust.setAddrLine3(addr3);
        cust.setAddrStateCd(state);
        cust.setAddrCountryCd(country);
        cust.setAddrZip(zip);
        cust.setFicoCreditScore(fico);
        customerRepository.save(cust);

        AccountEntity acct = new AccountEntity();
        acct.setAcctId(id);
        acct.setActiveStatus("Y");
        acct.setCurrBal(new BigDecimal(currBal));
        acct.setCreditLimit(new BigDecimal("5000.00"));
        acct.setCashCreditLimit(new BigDecimal("1000.00"));
        acct.setGroupId("A000000000");
        accountRepository.save(acct);

        cardXrefRepository.save(new CardXrefEntity(cardNum, id, id));
    }

    private void seedTx(String tranId, String cardNum, String desc, String amount) {
        TransactionEntity tx = new TransactionEntity();
        tx.setTranId(tranId);
        tx.setTranTypeCd("01");
        tx.setTranCatCd(1);
        tx.setTranSource("POS");
        tx.setTranDesc(desc);
        tx.setTranAmt(new BigDecimal(amount));
        tx.setTranCardNum(cardNum);
        tx.setTranOrigTs("2022-07-18-10.00.00.000000");
        tx.setTranProcTs("2022-07-18-10.00.00.000000");
        transactionRepository.save(tx);
    }
}
