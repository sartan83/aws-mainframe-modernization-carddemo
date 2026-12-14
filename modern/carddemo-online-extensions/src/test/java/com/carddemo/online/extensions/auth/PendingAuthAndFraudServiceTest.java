package com.carddemo.online.extensions.auth;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.AuthFraudReportEntity;
import com.carddemo.data.entity.AuthFraudReportId;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthDetailId;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.AuthFraudReportRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PendingAuthAndFraudServiceTest {

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private PendingAuthSummaryRepository summaryRepository;
    @Mock
    private PendingAuthDetailRepository detailRepository;
    @Mock
    private AuthFraudReportRepository fraudReportRepository;

    private CardDemoClock clock;
    private PendingAuthQueryService queryService;
    private AuthFraudService fraudService;

    @BeforeEach
    void setUp() {
        clock = CardDemoClock.fixed(LocalDateTime.of(2025, 6, 15, 10, 15, 0), ZoneOffset.UTC);
        queryService = new PendingAuthQueryService(
                accountRepository, customerRepository, summaryRepository, detailRepository, clock);
        fraudService = new AuthFraudService(
                detailRepository, summaryRepository, fraudReportRepository, clock);
    }

    @Test
    void summaryScreenPaginatesFiveRowsPerPage() {
        Long acctId = 10000000001L;
        AccountEntity acct = new AccountEntity();
        acct.setAcctId(acctId);
        acct.setActiveStatus("Y");
        acct.setCreditLimit(new BigDecimal("5000.00"));
        acct.setCurrBal(new BigDecimal("200.00"));

        PendingAuthSummaryEntity summary = new PendingAuthSummaryEntity();
        summary.setAcctId(acctId);
        summary.setCustId(100000001L);
        summary.setAcctStatus("Y");
        summary.setCreditLimit(new BigDecimal("5000.00"));
        summary.setCreditBalance(new BigDecimal("200.00"));
        summary.setApprovedAuthCnt(7);
        summary.setApprovedAuthAmt(new BigDecimal("700.00"));

        CustomerEntity cust = new CustomerEntity();
        cust.setCustId(100000001L);
        cust.setFirstName("Alice");
        cust.setLastName("Smith");

        List<PendingAuthDetailEntity> details = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            details.add(sampleDetail(acctId, 74000 + i, 800000000 + i, "00", "0000"));
        }

        when(accountRepository.findById(acctId)).thenReturn(Optional.of(acct));
        when(summaryRepository.findById(acctId)).thenReturn(Optional.of(summary));
        when(customerRepository.findById(100000001L)).thenReturn(Optional.of(cust));
        when(detailRepository.findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(acctId)).thenReturn(details);

        ScreenResponse page0 = queryService.getSummaryScreen(acctId, 0, new CardDemoCommarea());
        assertThat(page0.getNextScreen()).isEqualTo("COPAU00");
        assertThat((List<?>) page0.getFields().get("rows")).hasSize(5);
        assertThat(page0.getFields().get("hasNext")).isEqualTo(true);
        assertThat(page0.getFields().get("hasPrevious")).isEqualTo(false);
        assertThat(page0.getFields().get("custName")).isEqualTo("Alice Smith");

        ScreenResponse page1 = queryService.getSummaryScreen(acctId, 1, new CardDemoCommarea());
        assertThat((List<?>) page1.getFields().get("rows")).hasSize(2);
        assertThat(page1.getFields().get("hasNext")).isEqualTo(false);
        assertThat(page1.getFields().get("hasPrevious")).isEqualTo(true);

        ScreenResponse pastBottom = queryService.getSummaryScreen(acctId, 5, new CardDemoCommarea());
        assertThat(pastBottom.getMessage()).contains("bottom of the page");

        ScreenResponse noAcct = queryService.getSummaryScreen(null, 0, new CardDemoCommarea());
        assertThat(noAcct.getNextScreen()).isEqualTo("COPAU00");
        assertThat(noAcct.getFields().get("acctId")).isEqualTo("");
        assertThat((List<?>) noAcct.getFields().get("rows")).isEmpty();
        assertThat(noAcct.getMessage()).isEqualTo("Please enter a valid Account ID");
    }

    @Test
    void detailScreenDecodesDeclineReasonAndNavigatesNext() {
        Long acctId = 10000000001L;
        PendingAuthDetailEntity d1 = sampleDetail(acctId, 74000, 800000001, "05", "4100");
        PendingAuthDetailEntity d2 = sampleDetail(acctId, 74000, 800000002, "00", "0000");

        when(detailRepository.findById(new PendingAuthDetailId(acctId, 74000, 800000001)))
                .thenReturn(Optional.of(d1));
        when(detailRepository.findById(new PendingAuthDetailId(acctId, 74000, 800000002)))
                .thenReturn(Optional.of(d2));
        when(detailRepository.findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(acctId))
                .thenReturn(List.of(d1, d2));

        ScreenResponse detailResp = queryService.getDetailScreen(acctId, 74000, 800000001, new CardDemoCommarea());
        assertThat(detailResp.getNextScreen()).isEqualTo("COPAU01");
        assertThat(detailResp.getFields().get("authReason")).isEqualTo("4100-INSUFFICNT FUND");
        assertThat(detailResp.getFields().get("hasNext")).isEqualTo(true);

        ScreenResponse nextResp = queryService.getNextDetailScreen(acctId, 74000, 800000001, new CardDemoCommarea());
        assertThat(nextResp.getFields().get("authTime9c")).isEqualTo(800000002);
        assertThat(nextResp.getFields().get("authReason")).isEqualTo("0000-APPROVED");

        ScreenResponse lastResp = queryService.getNextDetailScreen(acctId, 74000, 800000002, new CardDemoCommarea());
        assertThat(lastResp.getMessage()).contains("Already at the last Authorization");
    }

    @Test
    void toggleFraudInsertsThenUpdatesAuthFraudReport() {
        Long acctId = 10000000001L;
        PendingAuthDetailEntity detail = sampleDetail(acctId, 74000, 856954999, "00", "0000");
        PendingAuthSummaryEntity summary = new PendingAuthSummaryEntity();
        summary.setAcctId(acctId);
        summary.setCustId(100000001L);

        when(detailRepository.findById(new PendingAuthDetailId(acctId, 74000, 856954999)))
                .thenReturn(Optional.of(detail));
        when(summaryRepository.findById(acctId)).thenReturn(Optional.of(summary));
        when(fraudReportRepository.findById(any(AuthFraudReportId.class))).thenReturn(Optional.empty());
        when(fraudReportRepository.save(any(AuthFraudReportEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(detailRepository.save(any(PendingAuthDetailEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        AuthFraudService.FraudToggleResult first = fraudService.toggleFraud(acctId, 74000, 856954999);
        assertThat(first.success()).isTrue();
        assertThat(first.fraudStatus()).isEqualTo("F");
        assertThat(first.operation()).isEqualTo("ADD SUCCESS");
        assertThat(detail.getAuthFraud()).isEqualTo("F");
        assertThat(detail.getFraudRptDate()).isEqualTo("06/15/25");

        when(fraudReportRepository.findById(any(AuthFraudReportId.class)))
                .thenReturn(Optional.of(first.report()));

        AuthFraudService.FraudToggleResult second = fraudService.toggleFraud(acctId, 74000, 856954999);
        assertThat(second.success()).isTrue();
        assertThat(second.fraudStatus()).isEqualTo("R");
        assertThat(second.operation()).isEqualTo("UPDT SUCCESS");
        assertThat(detail.getAuthFraud()).isEqualTo("R");
    }

    private static PendingAuthDetailEntity sampleDetail(
            Long acctId, int date9c, int time9c, String respCode, String respReason) {
        PendingAuthDetailEntity d = new PendingAuthDetailEntity();
        d.setAcctId(acctId);
        d.setAuthDate9c(date9c);
        d.setAuthTime9c(time9c);
        d.setAuthOrigDate("250615");
        d.setAuthOrigTime("143045");
        d.setCardNum("4000123456789012");
        d.setAuthType("AUTH");
        d.setCardExpiryDate("1228");
        d.setMessageType("0100");
        d.setMessageSource("VISA");
        d.setAuthIdCode("123456");
        d.setAuthRespCode(respCode);
        d.setAuthRespReason(respReason);
        d.setProcessingCode("000000");
        d.setTransactionAmt(new BigDecimal("100.00"));
        d.setApprovedAmt("00".equals(respCode) ? new BigDecimal("100.00") : BigDecimal.ZERO);
        d.setMerchantCategoryCode("5411");
        d.setAcquirerCountryCode("840");
        d.setPosEntryMode(5);
        d.setMerchantId("MERCH1");
        d.setMerchantName("ACME");
        d.setMerchantCity("AUSTIN");
        d.setMerchantState("TX");
        d.setMerchantZip("78701");
        d.setTransactionId("TXN001");
        d.setMatchStatus("00".equals(respCode) ? "P" : "D");
        d.setAuthFraud("");
        d.setFraudRptDate("");
        return d;
    }
}
