package com.carddemo.online.billpay.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.MessageSeverity;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.online.billpay.BillPaymentConstants;
import com.carddemo.online.billpay.dto.BillPaymentResult;
import com.carddemo.online.billpay.dto.BillPaymentResult.Outcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BillPaymentServiceTest {

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private CardXrefRepository cardXrefRepository;
    @Mock
    private TransactionRepository transactionRepository;

    private CardDemoClock clock;
    private BillPaymentService service;

    @BeforeEach
    void setUp() {
        clock = CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 15, 30, 45), ZoneOffset.UTC);
        service = new BillPaymentService(accountRepository, cardXrefRepository, transactionRepository, clock);
    }

    @Test
    void emptyAccountIdReturnsExactCobolMessage() {
        BillPaymentResult result = service.processBillPayment("   ", "");

        assertEquals(Outcome.VALIDATION_ERROR, result.outcome());
        assertEquals(BillPaymentConstants.MSG_ACCT_ID_EMPTY, result.message());
        assertEquals(MessageSeverity.ERROR, result.severity());
        assertEquals(BillPaymentConstants.FIELD_ACCT_ID, result.focusField());
        verifyNoInteractions(accountRepository, cardXrefRepository, transactionRepository);
    }

    @Test
    void nonElevenDigitAccountIdIsRejected() {
        BillPaymentResult shortId = service.processBillPayment("12345", "");
        assertEquals(Outcome.VALIDATION_ERROR, shortId.outcome());
        assertEquals(BillPaymentConstants.MSG_ACCT_ID_INVALID, shortId.message());

        BillPaymentResult alphaId = service.processBillPayment("0000000000A", "");
        assertEquals(Outcome.VALIDATION_ERROR, alphaId.outcome());
        assertEquals(BillPaymentConstants.MSG_ACCT_ID_INVALID, alphaId.message());

        verifyNoInteractions(accountRepository, cardXrefRepository, transactionRepository);
    }

    @Test
    void unknownAccountReturnsNotFoundMessage() {
        when(accountRepository.findById(999L)).thenReturn(Optional.empty());

        BillPaymentResult result = service.lookupAccount("00000000999");

        assertEquals(Outcome.NOT_FOUND, result.outcome());
        assertEquals(BillPaymentConstants.MSG_ACCT_NOT_FOUND, result.message());
        assertEquals(MessageSeverity.ERROR, result.severity());
    }

    @Test
    void zeroBalanceReturnsNothingToPayEvenWhenConfirmed() {
        AccountEntity account = account(1L, "0.00");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        BillPaymentResult result = service.processBillPayment("00000000001", "Y");

        assertEquals(Outcome.NOTHING_TO_PAY, result.outcome());
        assertEquals("You have nothing to pay...", result.message());
        assertEquals(MessageSeverity.ERROR, result.severity());
        assertEquals(new BigDecimal("0.00"), result.currentBalance());
        assertEquals("+0000000000.00", result.formattedBalance());
        assertFalse(result.paymentCompleted());
        verify(transactionRepository, never()).save(any());
        verify(accountRepository, never()).save(any());
    }

    @Test
    void negativeBalanceReturnsNothingToPay() {
        AccountEntity account = account(2L, "-45.25");
        when(accountRepository.findById(2L)).thenReturn(Optional.of(account));

        BillPaymentResult result = service.lookupAccount("00000000002");

        assertEquals(Outcome.NOTHING_TO_PAY, result.outcome());
        assertEquals("You have nothing to pay...", result.message());
        assertEquals("-0000000045.25", result.formattedBalance());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void positiveBalanceWithoutConfirmPromptsForConfirmation() {
        AccountEntity account = account(1L, "250.75");
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        BillPaymentResult result = service.processBillPayment("00000000001", "");

        assertEquals(Outcome.CONFIRMATION_REQUIRED, result.outcome());
        assertEquals("Confirm to make a bill payment...", result.message());
        assertEquals(MessageSeverity.INFO, result.severity());
        assertEquals(new BigDecimal("250.75"), result.currentBalance());
        assertEquals("+0000000250.75", result.formattedBalance());
        assertTrue(result.requiresConfirmation());
        assertEquals(BillPaymentConstants.FIELD_CONFIRM, result.focusField());
        verify(transactionRepository, never()).save(any());
        verify(accountRepository, never()).save(any());
    }

    @Test
    void invalidConfirmValueReturnsExactCobolError() {
        BillPaymentResult result = service.processBillPayment("00000000001", "X");

        assertEquals(Outcome.VALIDATION_ERROR, result.outcome());
        assertEquals("Invalid value. Valid values are (Y/N)...", result.message());
        assertEquals(MessageSeverity.ERROR, result.severity());
        assertEquals(BillPaymentConstants.FIELD_CONFIRM, result.focusField());
        verifyNoInteractions(accountRepository, cardXrefRepository, transactionRepository);
    }

    @Test
    void confirmNoClearsScreenWithoutTouchingDatabase() {
        BillPaymentResult lower = service.processBillPayment("00000000001", "n");
        BillPaymentResult upper = service.processBillPayment("00000000001", "N");

        for (BillPaymentResult result : new BillPaymentResult[]{lower, upper}) {
            assertEquals(Outcome.CLEARED, result.outcome());
            assertTrue(result.cleared());
            assertEquals("", result.acctId());
            assertNull(result.currentBalance());
            assertEquals("", result.confirm());
            assertEquals("", result.message());
        }
        verifyNoInteractions(accountRepository, cardXrefRepository, transactionRepository);
    }

    @Test
    void confirmedPaymentCreatesExactTransactRecordAndZeroesAccountBalance() {
        AccountEntity account = account(1L, "1234.56");
        CardXrefEntity xref = new CardXrefEntity("4000123456789012", 10L, 1L);
        TransactionEntity lastTran = new TransactionEntity();
        lastTran.setTranId("0000000000683580");

        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(1L)).thenReturn(Optional.of(xref));
        when(transactionRepository.findTopByOrderByTranIdDesc()).thenReturn(Optional.of(lastTran));
        when(transactionRepository.existsById("0000000000683581")).thenReturn(false);

        BillPaymentResult result = service.processBillPayment("00000000001", "y");

        assertEquals(Outcome.PAYMENT_SUCCESS, result.outcome());
        assertTrue(result.paymentCompleted());
        assertTrue(result.cleared());
        assertEquals(MessageSeverity.SUCCESS, result.severity());
        assertEquals("0000000000683581", result.transactionId());
        assertEquals(new BigDecimal("1234.56"), result.paidAmount());
        assertEquals("Payment successful. Your Transaction ID is 0000000000683581.", result.message());
        assertEquals("", result.acctId());
        assertNull(result.currentBalance());

        ArgumentCaptor<TransactionEntity> tranCaptor = ArgumentCaptor.forClass(TransactionEntity.class);
        verify(transactionRepository).save(tranCaptor.capture());
        TransactionEntity savedTran = tranCaptor.getValue();
        assertEquals("0000000000683581", savedTran.getTranId());
        assertEquals("02", savedTran.getTranTypeCd());
        assertEquals(2, savedTran.getTranCatCd());
        assertEquals("POS TERM", savedTran.getTranSource());
        assertEquals("BILL PAYMENT - ONLINE", savedTran.getTranDesc());
        assertEquals(new BigDecimal("1234.56"), savedTran.getTranAmt());
        assertEquals("4000123456789012", savedTran.getTranCardNum());
        assertEquals(999_999_999L, savedTran.getTranMerchantId());
        assertEquals("BILL PAYMENT", savedTran.getTranMerchantName());
        assertEquals("N/A", savedTran.getTranMerchantCity());
        assertEquals("N/A", savedTran.getTranMerchantZip());
        assertEquals("2026-12-14 15:30:45.000000", savedTran.getTranOrigTs());
        assertEquals("2026-12-14 15:30:45.000000", savedTran.getTranProcTs());

        ArgumentCaptor<AccountEntity> acctCaptor = ArgumentCaptor.forClass(AccountEntity.class);
        verify(accountRepository).save(acctCaptor.capture());
        assertEquals(new BigDecimal("0.00"), acctCaptor.getValue().getCurrBal());
    }

    @Test
    void confirmedPaymentOnEmptyTransactTableStartsAtOne() {
        AccountEntity account = account(5L, "50.00");
        CardXrefEntity xref = new CardXrefEntity("4000000000000005", 50L, 5L);

        when(accountRepository.findById(5L)).thenReturn(Optional.of(account));
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(5L)).thenReturn(Optional.of(xref));
        when(transactionRepository.findTopByOrderByTranIdDesc()).thenReturn(Optional.empty());
        when(transactionRepository.existsById("0000000000000001")).thenReturn(false);

        BillPaymentResult result = service.processBillPayment("00000000005", "Y");

        assertEquals(Outcome.PAYMENT_SUCCESS, result.outcome());
        assertEquals("0000000000000001", result.transactionId());
        assertEquals("Payment successful. Your Transaction ID is 0000000000000001.", result.message());
    }

    @Test
    void missingCardXrefReturnsNotFoundWithoutPersisting() {
        AccountEntity account = account(7L, "99.00");
        when(accountRepository.findById(7L)).thenReturn(Optional.of(account));
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(7L)).thenReturn(Optional.empty());

        BillPaymentResult result = service.processBillPayment("00000000007", "Y");

        assertEquals(Outcome.NOT_FOUND, result.outcome());
        assertEquals(BillPaymentConstants.MSG_ACCT_NOT_FOUND, result.message());
        verify(transactionRepository, never()).save(any());
        verify(accountRepository, never()).save(any());
    }

    @Test
    void duplicateTransactionIdReturnsErrorWithoutPersisting() {
        AccountEntity account = account(8L, "10.00");
        CardXrefEntity xref = new CardXrefEntity("4000000000000008", 80L, 8L);
        TransactionEntity lastTran = new TransactionEntity();
        lastTran.setTranId("0000000000000010");

        when(accountRepository.findById(8L)).thenReturn(Optional.of(account));
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(8L)).thenReturn(Optional.of(xref));
        when(transactionRepository.findTopByOrderByTranIdDesc()).thenReturn(Optional.of(lastTran));
        when(transactionRepository.existsById("0000000000000011")).thenReturn(true);

        BillPaymentResult result = service.processBillPayment("00000000008", "Y");

        assertEquals(Outcome.DUPLICATE_TRANSACTION, result.outcome());
        assertEquals(BillPaymentConstants.MSG_TRAN_ID_EXISTS, result.message());
        verify(transactionRepository, never()).save(any());
        verify(accountRepository, never()).save(any());
    }

    private static AccountEntity account(long id, String balance) {
        AccountEntity entity = new AccountEntity();
        entity.setAcctId(id);
        entity.setActiveStatus("Y");
        entity.setCurrBal(new BigDecimal(balance));
        return entity;
    }
}
