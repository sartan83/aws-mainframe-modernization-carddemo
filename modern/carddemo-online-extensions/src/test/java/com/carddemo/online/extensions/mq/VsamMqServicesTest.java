package com.carddemo.online.extensions.mq;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.repository.AccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VsamMqServicesTest {

    @Mock
    private AccountRepository accountRepository;

    private InMemoryCardDemoMessageTransport transport;
    private MqAccountLookupService accountLookupService;
    private MqDateService dateService;

    @BeforeEach
    void setUp() {
        transport = new InMemoryCardDemoMessageTransport();
        CardDemoClock clock = CardDemoClock.fixed(LocalDateTime.of(2025, 6, 15, 9, 5, 3), ZoneOffset.UTC);
        accountLookupService = new MqAccountLookupService(accountRepository, transport);
        dateService = new MqDateService(clock, transport);
    }

    @Test
    void coacct01ReturnsFormattedAccountResponseForValidInqaRequest() {
        AccountEntity acct = new AccountEntity();
        acct.setAcctId(10000000001L);
        acct.setActiveStatus("Y");
        acct.setCurrBal(new BigDecimal("125.50"));
        acct.setCreditLimit(new BigDecimal("5000.00"));
        acct.setCashCreditLimit(new BigDecimal("1000.00"));
        acct.setOpenDate("2020-01-15");
        acct.setExpirationDate("2028-01-15");
        acct.setReissueDate("2024-01-15");
        acct.setCurrCycCredit(new BigDecimal("50.00"));
        acct.setCurrCycDebit(new BigDecimal("175.50"));
        acct.setGroupId("GRP001");

        when(accountRepository.findById(10000000001L)).thenReturn(Optional.of(acct));

        CardDemoMessage reply = accountLookupService.requestReply("INQA10000000001");
        assertThat(reply.queueName()).isEqualTo(CardDemoMessageTransport.QUEUE_ACCT_REPLY);
        assertThat(reply.payload()).contains("ACCOUNT ID : 10000000001");
        assertThat(reply.payload()).contains("ACCOUNT STATUS : Y");
        assertThat(reply.payload()).contains("OPEN DATE : 2020-01-15");
        assertThat(reply.payload()).contains("GROUP ID : GRP001");
    }

    @Test
    void coacct01ReturnsInvalidRequestParametersOnNotFoundOrBadFunction() {
        when(accountRepository.findById(99999999999L)).thenReturn(Optional.empty());

        MqAccountLookupService.AccountLookupResult notFound = accountLookupService.evaluate("INQA99999999999");
        assertThat(notFound.found()).isFalse();
        assertThat(notFound.replyPayload()).isEqualTo("INVALID REQUEST PARAMETERS ACCT ID : 99999999999");

        MqAccountLookupService.AccountLookupResult badFunc = accountLookupService.evaluate("UPDA10000000001");
        assertThat(badFunc.found()).isFalse();
        assertThat(badFunc.replyPayload()).contains("FUNCTION : UPDA");
    }

    @Test
    void codate01ReturnsFormattedSystemDateAndTimeOverTransport() {
        CardDemoMessage reply = dateService.requestReply("GETDATE");
        assertThat(reply.queueName()).isEqualTo(CardDemoMessageTransport.QUEUE_DATE_REPLY);
        assertThat(reply.payload()).isEqualTo("SYSTEM DATE : 06-15-2025SYSTEM TIME : 09:05:03");
        assertThat(transport.depth(CardDemoMessageTransport.QUEUE_DATE_REPLY)).isEqualTo(1);
    }

    @Test
    void inMemoryTransportPreservesFifoOrderAndDrainLimit() {
        transport.send("TEST.Q", CardDemoMessage.request("TEST.Q", "TEST.REPLY", "M1"));
        transport.send("TEST.Q", CardDemoMessage.request("TEST.Q", "TEST.REPLY", "M2"));
        transport.send("TEST.Q", CardDemoMessage.request("TEST.Q", "TEST.REPLY", "M3"));

        assertThat(transport.depth("TEST.Q")).isEqualTo(3);
        List<CardDemoMessage> firstTwo = transport.drain("TEST.Q", 2);
        assertThat(firstTwo).extracting(CardDemoMessage::payload).containsExactly("M1", "M2");
        assertThat(transport.receive("TEST.Q")).map(CardDemoMessage::payload).contains("M3");
        assertThat(transport.receive("TEST.Q")).isEmpty();
    }
}
