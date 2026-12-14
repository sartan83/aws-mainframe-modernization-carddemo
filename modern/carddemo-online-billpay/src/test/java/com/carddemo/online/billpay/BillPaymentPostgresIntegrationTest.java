package com.carddemo.online.billpay;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.online.billpay.service.BillPaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest(classes = {
        CardDemoOnlineBillpayTestApplication.class,
        BillPaymentPostgresIntegrationTest.FixedClockConfig.class
})
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true"
})
class BillPaymentPostgresIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        CardDemoClock fixedTestClock() {
            return CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 18, 45, 0), ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BillPaymentService billPaymentService;

    @Autowired
    private CustomerRepository customerRepository;

    @MockitoSpyBean
    private AccountRepository accountRepository;

    @Autowired
    private CardXrefRepository cardXrefRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @BeforeEach
    void setUpData() {
        reset(accountRepository);
        transactionRepository.deleteAll();
        cardXrefRepository.deleteAll();
        accountRepository.deleteAll();
        customerRepository.deleteAll();

        CustomerEntity cust = new CustomerEntity();
        cust.setCustId(100L);
        cust.setFirstName("Jane");
        cust.setLastName("Doe");
        cust.setSsn("123456789");
        cust.setPriCardHolderInd("Y");
        cust.setFicoCreditScore(750);
        customerRepository.save(cust);

        AccountEntity acctPositive = new AccountEntity();
        acctPositive.setAcctId(1L);
        acctPositive.setActiveStatus("Y");
        acctPositive.setCurrBal(new BigDecimal("425.80"));
        acctPositive.setCreditLimit(new BigDecimal("5000.00"));
        acctPositive.setCashCreditLimit(new BigDecimal("1000.00"));
        acctPositive.setGroupId("A000000001");
        accountRepository.save(acctPositive);

        AccountEntity acctZero = new AccountEntity();
        acctZero.setAcctId(2L);
        acctZero.setActiveStatus("Y");
        acctZero.setCurrBal(new BigDecimal("0.00"));
        acctZero.setCreditLimit(new BigDecimal("5000.00"));
        acctZero.setCashCreditLimit(new BigDecimal("1000.00"));
        acctZero.setGroupId("A000000001");
        accountRepository.save(acctZero);

        cardXrefRepository.save(new CardXrefEntity("4000111122223333", 100L, 1L));
        cardXrefRepository.save(new CardXrefEntity("4000444455556666", 100L, 2L));

        TransactionEntity seedTran = new TransactionEntity();
        seedTran.setTranId("0000000000000100");
        seedTran.setTranTypeCd("01");
        seedTran.setTranCatCd(1);
        seedTran.setTranSource("POS TERM");
        seedTran.setTranDesc("SEED PURCHASE");
        seedTran.setTranAmt(new BigDecimal("425.80"));
        seedTran.setTranCardNum("4000111122223333");
        seedTran.setTranOrigTs("2026-12-01 09:00:00.000000");
        seedTran.setTranProcTs("2026-12-01 09:00:00.000000");
        transactionRepository.save(seedTran);
    }

    @Test
    void fullBillPayFlowCommitsTransactAndZeroesBalanceThenRejectsSecondPayment() throws Exception {
        // Step 1: Lookup balance
        mockMvc.perform(get("/api/billpay/00000000001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Confirm to make a bill payment..."))
                .andExpect(jsonPath("$.fields.currentBalance").value(425.80));

        // Step 2: Confirm with Y
        mockMvc.perform(post("/api/billpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"acctId\":\"00000000001\",\"confirm\":\"Y\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Payment successful. Your Transaction ID is 0000000000000101."))
                .andExpect(jsonPath("$.messageSeverity").value("SUCCESS"))
                .andExpect(jsonPath("$.fields.transactionId").value("0000000000000101"))
                .andExpect(jsonPath("$.fields.paidAmount").value(425.80));

        // Verify PostgreSQL state
        AccountEntity updatedAcct = accountRepository.findById(1L).orElseThrow();
        assertEquals(new BigDecimal("0.00"), updatedAcct.getCurrBal());

        TransactionEntity createdTran = transactionRepository.findById("0000000000000101").orElseThrow();
        assertEquals("02", createdTran.getTranTypeCd());
        assertEquals(2, createdTran.getTranCatCd());
        assertEquals("POS TERM", createdTran.getTranSource());
        assertEquals("BILL PAYMENT - ONLINE", createdTran.getTranDesc());
        assertEquals(new BigDecimal("425.80"), createdTran.getTranAmt());
        assertEquals("4000111122223333", createdTran.getTranCardNum());
        assertEquals(999_999_999L, createdTran.getTranMerchantId());
        assertEquals("BILL PAYMENT", createdTran.getTranMerchantName());
        assertEquals("N/A", createdTran.getTranMerchantCity());
        assertEquals("N/A", createdTran.getTranMerchantZip());
        assertEquals("2026-12-14 18:45:00.000000", createdTran.getTranOrigTs());
        assertEquals("2026-12-14 18:45:00.000000", createdTran.getTranProcTs());

        // Step 3: Attempting to pay again returns "You have nothing to pay..."
        mockMvc.perform(post("/api/billpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"acctId\":\"00000000001\",\"confirm\":\"Y\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("You have nothing to pay..."));

        assertEquals(2, transactionRepository.count());
    }

    @Test
    void zeroBalanceAccountReturnsNothingToPayAndWritesNothing() throws Exception {
        mockMvc.perform(post("/api/billpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"acctId\":\"00000000002\",\"confirm\":\"Y\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("You have nothing to pay..."));

        assertEquals(1, transactionRepository.count());
        assertEquals(new BigDecimal("0.00"), accountRepository.findById(2L).orElseThrow().getCurrBal());
    }

    @Test
    void accountUpdateFailureRollsBackTransactionInsertAtomically() {
        doThrow(new RuntimeException("Simulated ACCTDAT write failure"))
                .when(accountRepository).save(any(AccountEntity.class));

        assertThrows(RuntimeException.class,
                () -> billPaymentService.processBillPayment("00000000001", "Y"));

        reset(accountRepository);

        // Neither the new TRANSACT row nor the ACCTDAT balance zeroing may be committed
        assertEquals(1, transactionRepository.count());
        assertEquals(new BigDecimal("425.80"), accountRepository.findById(1L).orElseThrow().getCurrBal());
    }
}
