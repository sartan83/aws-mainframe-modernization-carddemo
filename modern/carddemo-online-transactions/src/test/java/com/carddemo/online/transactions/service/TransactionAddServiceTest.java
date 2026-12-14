package com.carddemo.online.transactions.service;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.DateValidationService;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.online.transactions.dto.TransactionAddRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionAddServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private CardXrefRepository cardXrefRepository;

    private TransactionAddService service;

    @BeforeEach
    void setUp() {
        service = new TransactionAddService(transactionRepository, cardXrefRepository, new DateValidationService());
    }

    @Test
    void addTransactionSucceedsWithAccountLookupAndSequenceGeneration() {
        CardXrefEntity xref = new CardXrefEntity("4000123456789012", 1001L, 12345678901L);
        when(cardXrefRepository.findByAcctId(12345678901L)).thenReturn(List.of(xref));
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(12345678901L)).thenReturn(Optional.of(xref));

        TransactionEntity last = new TransactionEntity();
        last.setTranId("0000000000000099");
        when(transactionRepository.findTopByOrderByTranIdDesc()).thenReturn(Optional.of(last));
        when(transactionRepository.existsById("0000000000000100")).thenReturn(false);
        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionAddRequest req = validRequest();
        req.setCardNum("");
        req.setConfirm("Y");

        ScreenResponse response = service.addTransaction(req, new CardDemoCommarea());

        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.SUCCESS);
        assertThat(response.getMessage()).isEqualTo("Transaction added successfully.  Your Tran ID is 0000000000000100.");
        assertThat(response.getFields().get("tranId")).isEqualTo("0000000000000100");

        ArgumentCaptor<TransactionEntity> captor = ArgumentCaptor.forClass(TransactionEntity.class);
        verify(transactionRepository).save(captor.capture());
        TransactionEntity saved = captor.getValue();
        assertThat(saved.getTranId()).isEqualTo("0000000000000100");
        assertThat(saved.getTranCardNum()).isEqualTo("4000123456789012");
        assertThat(saved.getTranAmt()).isEqualByComparingTo(new BigDecimal("125.50"));
    }

    @Test
    void addTransactionSucceedsWithCardLookupOnlyAndStartsAtOneWhenTableEmpty() {
        CardXrefEntity xref = new CardXrefEntity("4000123456789012", 1001L, 12345678901L);
        when(cardXrefRepository.findById("4000123456789012")).thenReturn(Optional.of(xref));
        when(transactionRepository.findTopByOrderByTranIdDesc()).thenReturn(Optional.empty());
        when(transactionRepository.existsById("0000000000000001")).thenReturn(false);
        when(transactionRepository.save(any(TransactionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        TransactionAddRequest req = validRequest();
        req.setAcctId("");
        req.setCardNum("4000123456789012");
        req.setConfirm("y");

        ScreenResponse response = service.addTransaction(req, new CardDemoCommarea());

        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.SUCCESS);
        assertThat(response.getMessage()).contains("Transaction added successfully");
        assertThat(response.getFields().get("tranId")).isEqualTo("0000000000000001");
    }

    @Test
    void addTransactionRejectsMismatchedAccountAndCard() {
        CardXrefEntity acctXref = new CardXrefEntity("4000123456789012", 1001L, 12345678901L);
        CardXrefEntity otherCard = new CardXrefEntity("5000999988887777", 2002L, 99999999999L);
        when(cardXrefRepository.findByAcctId(12345678901L)).thenReturn(List.of(acctXref));
        when(cardXrefRepository.findById("5000999988887777")).thenReturn(Optional.of(otherCard));

        TransactionAddRequest req = validRequest();
        req.setCardNum("5000999988887777");
        req.setConfirm("Y");

        ScreenResponse response = service.addTransaction(req, new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getMessage()).isEqualTo(TransactionAddService.MSG_ACCT_CARD_MISMATCH);
    }

    @Test
    void addTransactionRejectsMissingKeyAndInvalidAmountAndInvalidDate() {
        TransactionAddRequest emptyKey = validRequest();
        emptyKey.setAcctId("");
        emptyKey.setCardNum("");
        assertThat(service.addTransaction(emptyKey, new CardDemoCommarea()).getMessage())
                .isEqualTo(TransactionAddService.MSG_ACCT_OR_CARD_REQUIRED);

        CardXrefEntity xref = new CardXrefEntity("4000123456789012", 1001L, 12345678901L);
        when(cardXrefRepository.findByAcctId(12345678901L)).thenReturn(List.of(xref));
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(12345678901L)).thenReturn(Optional.of(xref));

        TransactionAddRequest badAmt = validRequest();
        badAmt.setCardNum("");
        badAmt.setTranAmt("125.50");
        assertThat(service.addTransaction(badAmt, new CardDemoCommarea()).getMessage())
                .isEqualTo(TransactionAddService.MSG_AMT_FORMAT);

        TransactionAddRequest badDateFormat = validRequest();
        badDateFormat.setCardNum("");
        badDateFormat.setTranOrigDate("07/15/2026");
        assertThat(service.addTransaction(badDateFormat, new CardDemoCommarea()).getMessage())
                .isEqualTo(TransactionAddService.MSG_ORIG_DATE_FORMAT);

        TransactionAddRequest badCalendarDate = validRequest();
        badCalendarDate.setCardNum("");
        badCalendarDate.setTranProcDate("2026-02-30");
        assertThat(service.addTransaction(badCalendarDate, new CardDemoCommarea()).getMessage())
                .isEqualTo(TransactionAddService.MSG_PROC_DATE_INVALID);
    }

    @Test
    void addTransactionPromptsForConfirmationAndRejectsInvalidConfirmFlag() {
        CardXrefEntity xref = new CardXrefEntity("4000123456789012", 1001L, 12345678901L);
        when(cardXrefRepository.findByAcctId(12345678901L)).thenReturn(List.of(xref));
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(12345678901L)).thenReturn(Optional.of(xref));

        TransactionAddRequest unconfirmed = validRequest();
        unconfirmed.setCardNum("");
        unconfirmed.setConfirm("");
        ScreenResponse prompt = service.addTransaction(unconfirmed, new CardDemoCommarea());
        assertThat(prompt.getMessage()).isEqualTo(TransactionAddService.MSG_CONFIRM_PROMPT);
        TransactionAddRequest resolvedForm = (TransactionAddRequest) prompt.getFields().get("form");
        assertThat(resolvedForm.getCardNum()).isEqualTo("4000123456789012");

        TransactionAddRequest badConfirm = validRequest();
        badConfirm.setCardNum("");
        badConfirm.setConfirm("Z");
        ScreenResponse invalid = service.addTransaction(badConfirm, new CardDemoCommarea());
        assertThat(invalid.getMessageSeverity()).isEqualTo(MessageSeverity.ERROR);
        assertThat(invalid.getMessage()).isEqualTo(TransactionAddService.MSG_INVALID_CONFIRM);
    }

    @Test
    void copyLastTransactionPopulatesFormFromLatestEntity() {
        CardXrefEntity xref = new CardXrefEntity("4000123456789012", 1001L, 12345678901L);
        when(cardXrefRepository.findByAcctId(12345678901L)).thenReturn(List.of(xref));
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(12345678901L)).thenReturn(Optional.of(xref));

        TransactionEntity last = new TransactionEntity();
        last.setTranId("0000000000000050");
        last.setTranTypeCd("02");
        last.setTranCatCd(2001);
        last.setTranSource("POS");
        last.setTranAmt(new BigDecimal("-45.25"));
        last.setTranDesc("Last Purchase");
        last.setTranOrigTs("2026-07-10-12.00.00.000000");
        last.setTranProcTs("2026-07-11-12.00.00.000000");
        last.setTranMerchantId(555123L);
        last.setTranMerchantName("Acme Store");
        last.setTranMerchantCity("Austin");
        last.setTranMerchantZip("78701");
        when(transactionRepository.findTopByOrderByTranIdDesc()).thenReturn(Optional.of(last));

        ScreenResponse response = service.copyLastTransaction("12345678901", "", new CardDemoCommarea());

        assertThat(response.getMessage()).isEqualTo(TransactionAddService.MSG_CONFIRM_PROMPT);
        TransactionAddRequest copied = (TransactionAddRequest) response.getFields().get("form");
        assertThat(copied.getCardNum()).isEqualTo("4000123456789012");
        assertThat(copied.getTranAmt()).isEqualTo("-00000045.25");
        assertThat(copied.getTranOrigDate()).isEqualTo("2026-07-10");
        assertThat(copied.getTranProcDate()).isEqualTo("2026-07-11");
        assertThat(copied.getMerchantName()).isEqualTo("Acme Store");
    }

    private static TransactionAddRequest validRequest() {
        TransactionAddRequest req = new TransactionAddRequest();
        req.setAcctId("12345678901");
        req.setCardNum("4000123456789012");
        req.setTranTypeCd("01");
        req.setTranCatCd("1001");
        req.setTranSource("POS");
        req.setTranDesc("Test Purchase");
        req.setTranAmt("+00000125.50");
        req.setTranOrigDate("2026-07-15");
        req.setTranProcDate("2026-07-16");
        req.setMerchantId("123456789");
        req.setMerchantName("CardDemo Mart");
        req.setMerchantCity("Seattle");
        req.setMerchantZip("98101");
        return req;
    }
}
