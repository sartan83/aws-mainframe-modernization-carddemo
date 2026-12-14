package com.carddemo.online.extensions.auth;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import com.carddemo.online.extensions.mq.CardDemoMessage;
import com.carddemo.online.extensions.mq.CardDemoMessageTransport;
import com.carddemo.online.extensions.mq.InMemoryCardDemoMessageTransport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthorizationDecisionServiceTest {

    @Mock
    private CardXrefRepository cardXrefRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private PendingAuthSummaryRepository summaryRepository;
    @Mock
    private PendingAuthDetailRepository detailRepository;

    private InMemoryCardDemoMessageTransport transport;
    private CardDemoClock clock;
    private AuthorizationDecisionService service;

    @BeforeEach
    void setUp() {
        transport = new InMemoryCardDemoMessageTransport();
        clock = CardDemoClock.fixed(LocalDateTime.of(2025, 6, 15, 14, 30, 45), ZoneOffset.UTC);
        service = new AuthorizationDecisionService(
                cardXrefRepository,
                accountRepository,
                customerRepository,
                summaryRepository,
                detailRepository,
                transport,
                clock);
    }

    @Test
    void decideApprovesWhenWithinAvailableCreditAndUpdatesSummaryAndDetail() {
        setupValidCard("4000123456789012", 10000000001L, 100000001L, "Y",
                new BigDecimal("5000.00"), new BigDecimal("1000.00"));
        when(summaryRepository.findById(10000000001L)).thenReturn(Optional.empty());

        AuthorizationRequest req = sampleRequest("4000123456789012", new BigDecimal("250.00"), "TXN000000000001");
        AuthorizationResponse resp = service.decide(req);

        assertThat(resp.isApproved()).isTrue();
        assertThat(resp.authRespCode()).isEqualTo("00");
        assertThat(resp.authRespReason()).isEqualTo("0000");
        assertThat(resp.approvedAmt()).isEqualByComparingTo("250.00");
        assertThat(resp.authIdCode()).hasSize(6);

        ArgumentCaptor<PendingAuthSummaryEntity> summaryCaptor = ArgumentCaptor.forClass(PendingAuthSummaryEntity.class);
        verify(summaryRepository).save(summaryCaptor.capture());
        PendingAuthSummaryEntity savedSummary = summaryCaptor.getValue();
        assertThat(savedSummary.getApprovedAuthCnt()).isEqualTo(1);
        assertThat(savedSummary.getApprovedAuthAmt()).isEqualByComparingTo("250.00");
        assertThat(savedSummary.getCreditBalance()).isEqualByComparingTo("1250.00");

        ArgumentCaptor<PendingAuthDetailEntity> detailCaptor = ArgumentCaptor.forClass(PendingAuthDetailEntity.class);
        verify(detailRepository).save(detailCaptor.capture());
        PendingAuthDetailEntity savedDetail = detailCaptor.getValue();
        assertThat(savedDetail.getAcctId()).isEqualTo(10000000001L);
        assertThat(savedDetail.getMatchStatus()).isEqualTo("P");
        assertThat(savedDetail.getAuthDate9c()).isEqualTo(AuthorizationDecisionService.computeAuthDate9c(LocalDate.of(2025, 6, 15)));
        assertThat(savedDetail.getAuthTime9c()).isEqualTo(AuthorizationDecisionService.computeAuthTime9c(LocalTime.of(14, 30, 45)));
    }

    @Test
    void decideDeclinesWith4100WhenInsufficientFunds() {
        setupValidCard("4000123456789012", 10000000001L, 100000001L, "Y",
                new BigDecimal("1000.00"), new BigDecimal("900.00"));
        when(summaryRepository.findById(10000000001L)).thenReturn(Optional.empty());

        AuthorizationRequest req = sampleRequest("4000123456789012", new BigDecimal("250.00"), "TXN000000000002");
        AuthorizationResponse resp = service.decide(req);

        assertThat(resp.isApproved()).isFalse();
        assertThat(resp.authRespCode()).isEqualTo("05");
        assertThat(resp.authRespReason()).isEqualTo("4100");
        assertThat(resp.approvedAmt()).isEqualByComparingTo("0.00");

        ArgumentCaptor<PendingAuthSummaryEntity> summaryCaptor = ArgumentCaptor.forClass(PendingAuthSummaryEntity.class);
        verify(summaryRepository).save(summaryCaptor.capture());
        assertThat(summaryCaptor.getValue().getDeclinedAuthCnt()).isEqualTo(1);
        assertThat(summaryCaptor.getValue().getDeclinedAuthAmt()).isEqualByComparingTo("250.00");
    }

    @Test
    void decideDeclinesWith4300WhenAccountClosed() {
        setupValidCard("4000123456789012", 10000000001L, 100000001L, "N",
                new BigDecimal("5000.00"), new BigDecimal("0.00"));
        when(summaryRepository.findById(10000000001L)).thenReturn(Optional.empty());

        AuthorizationResponse resp = service.decide(
                sampleRequest("4000123456789012", new BigDecimal("50.00"), "TXN000000000003"));

        assertThat(resp.isApproved()).isFalse();
        assertThat(resp.authRespCode()).isEqualTo("05");
        assertThat(resp.authRespReason()).isEqualTo("4300");
    }

    @Test
    void decideDeclinesWith3100WhenCardNotFound() {
        when(cardXrefRepository.findById("9999000000000000")).thenReturn(Optional.empty());

        AuthorizationResponse resp = service.decide(
                sampleRequest("9999000000000000", new BigDecimal("50.00"), "TXN000000000004"));

        assertThat(resp.isApproved()).isFalse();
        assertThat(resp.authRespCode()).isEqualTo("05");
        assertThat(resp.authRespReason()).isEqualTo("3100");
        verify(summaryRepository, never()).save(any());
        verify(detailRepository, never()).save(any());
    }

    @Test
    void processQueueDrainsCsvMessagesAndSendsRepliesWithCorrelationId() {
        setupValidCard("4000123456789012", 10000000001L, 100000001L, "Y",
                new BigDecimal("5000.00"), new BigDecimal("100.00"));
        when(summaryRepository.findById(10000000001L)).thenReturn(Optional.empty());

        AuthorizationRequest req = sampleRequest("4000123456789012", new BigDecimal("75.50"), "TXNMQ0000000001");
        CardDemoMessage msg = new CardDemoMessage(
                CardDemoMessageTransport.QUEUE_AUTH_REQUEST,
                CardDemoMessageTransport.QUEUE_AUTH_REPLY,
                "CORREL-123",
                "MSG-123",
                req.toCsv());
        transport.send(CardDemoMessageTransport.QUEUE_AUTH_REQUEST, msg);

        List<CardDemoMessage> replies = service.processQueue(
                CardDemoMessageTransport.QUEUE_AUTH_REQUEST,
                CardDemoMessageTransport.QUEUE_AUTH_REPLY);

        assertThat(replies).hasSize(1);
        assertThat(replies.get(0).correlationId()).isEqualTo("CORREL-123");
        assertThat(replies.get(0).payload()).contains("4000123456789012,TXNMQ0000000001,");
        assertThat(replies.get(0).payload()).contains(",00,0000,75.50");
        assertThat(transport.depth(CardDemoMessageTransport.QUEUE_AUTH_REQUEST)).isZero();
        assertThat(transport.depth(CardDemoMessageTransport.QUEUE_AUTH_REPLY)).isEqualTo(1);
    }

    @Test
    void ninesComplementKeysSortNewestFirstAscending() {
        int earlierDate = AuthorizationDecisionService.computeAuthDate9c(LocalDate.of(2025, 6, 14));
        int laterDate = AuthorizationDecisionService.computeAuthDate9c(LocalDate.of(2025, 6, 15));
        assertThat(laterDate).isLessThan(earlierDate);

        int earlierTime = AuthorizationDecisionService.computeAuthTime9c(LocalTime.of(9, 0, 0));
        int laterTime = AuthorizationDecisionService.computeAuthTime9c(LocalTime.of(14, 30, 0));
        assertThat(laterTime).isLessThan(earlierTime);
    }

    private void setupValidCard(
            String cardNum, Long acctId, Long custId, String status,
            BigDecimal creditLimit, BigDecimal currBal) {
        CardXrefEntity xref = new CardXrefEntity();
        xref.setCardNum(cardNum);
        xref.setAcctId(acctId);
        xref.setCustId(custId);

        AccountEntity acct = new AccountEntity();
        acct.setAcctId(acctId);
        acct.setActiveStatus(status);
        acct.setCreditLimit(creditLimit);
        acct.setCashCreditLimit(new BigDecimal("1000.00"));
        acct.setCurrBal(currBal);

        CustomerEntity cust = new CustomerEntity();
        cust.setCustId(custId);
        cust.setFirstName("Jane");
        cust.setLastName("Doe");

        when(cardXrefRepository.findById(cardNum)).thenReturn(Optional.of(xref));
        when(accountRepository.findById(acctId)).thenReturn(Optional.of(acct));
        when(customerRepository.findById(custId)).thenReturn(Optional.of(cust));
    }

    private static AuthorizationRequest sampleRequest(String cardNum, BigDecimal amount, String txnId) {
        return new AuthorizationRequest(
                "250615", "143045", cardNum, "AUTH", "1228",
                "0100", "VISA", "000000", amount,
                "5411", "840", "05", "MERCH0000000001",
                "ACME GROCERY", "AUSTIN", "TX", "78701", txnId);
    }
}
