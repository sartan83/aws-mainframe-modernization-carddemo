package com.carddemo.data.repository;

import com.carddemo.data.CardDemoDataTestApplication;
import com.carddemo.data.codec.ImsPendingAuthUnloadCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.AuthFraudReportEntity;
import com.carddemo.data.entity.AuthFraudReportId;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.DisclosureGroupEntity;
import com.carddemo.data.entity.DisclosureGroupId;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceId;
import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionCategoryId;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.entity.TransactionTypeEntity;
import com.carddemo.data.entity.UserSecurityEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@DataJpaTest
@ContextConfiguration(classes = CardDemoDataTestApplication.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true"
})
class CardDemoDataPostgresRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired UserSecurityRepository userSecurityRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired AccountRepository accountRepository;
    @Autowired CardRepository cardRepository;
    @Autowired CardXrefRepository cardXrefRepository;
    @Autowired TransactionTypeRepository transactionTypeRepository;
    @Autowired TransactionCategoryRepository transactionCategoryRepository;
    @Autowired DisclosureGroupRepository disclosureGroupRepository;
    @Autowired TransactionCategoryBalanceRepository transactionCategoryBalanceRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired PendingAuthSummaryRepository pendingAuthSummaryRepository;
    @Autowired PendingAuthDetailRepository pendingAuthDetailRepository;
    @Autowired AuthFraudReportRepository authFraudReportRepository;

    @Test
    void flywaySchemaAndAll13RepositoriesRoundTrip() throws IOException {
        // 1. usrsec
        userSecurityRepository.save(new UserSecurityEntity("ADMIN001", "MARGARET", "GOLD", "PASSWORD", "A"));
        assertEquals(1, userSecurityRepository.findByUserType("A").size());
        assertEquals(1, userSecurityRepository.findByUserIdGreaterThanEqualOrderByUserIdAsc("ADMIN001", PageRequest.of(0, 10)).getTotalElements());

        // 2. custdat
        CustomerEntity cust = new CustomerEntity();
        cust.setCustId(1L);
        cust.setFirstName("Immanuel");
        cust.setLastName("Kunde");
        cust.setSsn("123456789");
        cust.setPriCardHolderInd("Y");
        cust.setFicoCreditScore(740);
        customerRepository.save(cust);
        assertEquals(1, customerRepository.findByLastNameIgnoreCase("kunde").size());

        // 3. acctdat
        AccountEntity acct = new AccountEntity();
        acct.setAcctId(1L);
        acct.setActiveStatus("Y");
        acct.setCurrBal(new BigDecimal("19.40"));
        acct.setCreditLimit(new BigDecimal("202.00"));
        acct.setCashCreditLimit(new BigDecimal("102.00"));
        acct.setGroupId("A000000000");
        accountRepository.save(acct);
        assertEquals(new BigDecimal("19.40"), accountRepository.findById(1L).orElseThrow().getCurrBal());

        // 4. carddat
        cardRepository.save(new CardEntity("0500024453765740", 1L, 747, "Immanuel Kunde", "2028-11-20", "Y"));
        assertEquals(1, cardRepository.findByAcctIdOrderByCardNumAsc(1L).size());

        // 5. cardxref
        cardXrefRepository.save(new CardXrefEntity("0500024453765740", 1L, 1L));
        assertEquals(1, cardXrefRepository.findByCustId(1L).size());
        assertTrue(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(1L).isPresent());

        // 6. trantype & 7. trancatg
        transactionTypeRepository.save(new TransactionTypeEntity("01", "Purchase"));
        transactionCategoryRepository.save(new TransactionCategoryEntity("01", 1, "Regular Sales Draft"));
        assertTrue(transactionCategoryRepository.findById(new TransactionCategoryId("01", 1)).isPresent());

        // 8. discgrp
        disclosureGroupRepository.save(new DisclosureGroupEntity("A000000000", "01", 1, new BigDecimal("15.00")));
        assertEquals(
                new BigDecimal("15.00"),
                disclosureGroupRepository.findById(new DisclosureGroupId("A000000000", "01", 1)).orElseThrow().getIntRate());

        // 9. tcatbalf
        transactionCategoryBalanceRepository.save(new TransactionCategoryBalanceEntity(1L, "01", 1, new BigDecimal("19.40")));
        assertEquals(
                new BigDecimal("19.40"),
                transactionCategoryBalanceRepository.findById(new TransactionCategoryBalanceId(1L, "01", 1)).orElseThrow().getTranCatBal());

        // 10. transact
        TransactionEntity tran = new TransactionEntity();
        tran.setTranId("0000000000683580");
        tran.setTranTypeCd("01");
        tran.setTranCatCd(1);
        tran.setTranSource("POS TERM");
        tran.setTranDesc("Purchase at Abshire-Lowe");
        tran.setTranAmt(new BigDecimal("19.40"));
        tran.setTranCardNum("0500024453765740");
        tran.setTranOrigTs("2022-07-01-01.00.00.000000");
        tran.setTranProcTs("2022-07-01-02.00.00.000000");
        transactionRepository.save(tran);
        assertEquals(1, transactionRepository.findByTranCardNumOrderByTranProcTsAsc("0500024453765740").size());
        assertEquals(1, transactionRepository.findByTranProcTsBetweenOrderByTranProcTsAscTranIdAsc(
                "2022-07-01-00.00.00.000000", "2022-07-02-00.00.00.000000").size());

        // 11. pending_auth_summary & 12. pending_auth_detail loaded from real IMSDATA.DBPAUTP0.dat
        Path repoRoot = Path.of("").toAbsolutePath();
        while (repoRoot != null && !Files.isDirectory(repoRoot.resolve("app/app-authorization-ims-db2-mq"))) {
            repoRoot = repoRoot.getParent();
        }
        assertNotNull(repoRoot);
        byte[] imsBytes = Files.readAllBytes(
                repoRoot.resolve("app/app-authorization-ims-db2-mq/data/EBCDIC/AWS.M2.CARDDEMO.IMSDATA.DBPAUTP0.dat"));
        ImsPendingAuthUnloadCodec.UnloadDataset unload = ImsPendingAuthUnloadCodec.parseUnloadFile(imsBytes);
        pendingAuthSummaryRepository.saveAll(unload.summaries());
        pendingAuthDetailRepository.saveAll(unload.details());
        pendingAuthSummaryRepository.flush();
        pendingAuthDetailRepository.flush();

        assertEquals(21, pendingAuthSummaryRepository.count());
        assertEquals(202, pendingAuthDetailRepository.count());
        List<PendingAuthSummaryEntity> cust1Summaries = pendingAuthSummaryRepository.findByCustId(1L);
        assertEquals(1, cust1Summaries.size());
        List<PendingAuthDetailEntity> acct1Details = pendingAuthDetailRepository.findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(1L);
        assertTrue(acct1Details.size() > 0);

        // 13. auth_fraud_report
        LocalDateTime authTs = LocalDateTime.of(2023, 10, 27, 4, 12, 52);
        AuthFraudReportEntity fraud = new AuthFraudReportEntity();
        fraud.setCardNum("0500024453765740");
        fraud.setAuthTs(authTs);
        fraud.setAuthType("AUTH");
        fraud.setTransactionAmt(new BigDecimal("250.00"));
        fraud.setApprovedAmt(new BigDecimal("250.00"));
        fraud.setPosEntryMode((short) 5);
        fraud.setAuthFraud("F");
        fraud.setFraudRptDate(LocalDate.of(2023, 10, 28));
        fraud.setAcctId(1L);
        fraud.setCustId(1L);
        authFraudReportRepository.save(fraud);
        assertTrue(authFraudReportRepository.findById(new AuthFraudReportId("0500024453765740", authTs)).isPresent());
        assertEquals(1, authFraudReportRepository.findByAcctIdOrderByAuthTsDesc(1L).size());
    }
}
