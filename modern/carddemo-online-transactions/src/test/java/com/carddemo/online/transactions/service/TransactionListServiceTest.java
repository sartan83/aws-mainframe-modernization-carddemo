package com.carddemo.online.transactions.service;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.PagingResult;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.online.transactions.dto.TransactionListRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionListServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    private TransactionListService service;

    @BeforeEach
    void setUp() {
        service = new TransactionListService(transactionRepository);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listTransactionsReturnsTenRowsAndDetectsNextPage() {
        List<TransactionEntity> eleven = buildTransactions(1, 11);
        when(transactionRepository.findByTranIdGreaterThanEqualOrderByTranIdAsc(eq(""), any(Pageable.class)))
                .thenReturn(new PageImpl<>(eleven));

        CardDemoCommarea commarea = new CardDemoCommarea();
        ScreenResponse response = service.listTransactions("", commarea);

        assertThat(response.getNextScreen()).isEqualTo("COTRN00C");
        assertThat(response.hasErrors()).isFalse();
        assertThat(response.getMessage()).isEmpty();

        PagingResult<TransactionListRow> page = (PagingResult<TransactionListRow>) response.getFields().get("page");
        assertThat(page.items()).hasSize(10);
        assertThat(page.pageNumber()).isEqualTo(1);
        assertThat(page.hasNext()).isTrue();
        assertThat(page.hasPrevious()).isFalse();
        assertThat(page.firstKey()).isEqualTo("0000000000000001");
        assertThat(page.lastKey()).isEqualTo("0000000000000010");

        TransactionListRow first = page.items().getFirst();
        assertThat(first.origDate()).isEqualTo("07/15/26");
        assertThat(first.formattedAmount()).isEqualTo("+00000010.00");
        assertThat(first.displayDescription().length()).isLessThanOrEqualTo(26);
    }

    @Test
    void listTransactionsRejectsNonNumericSearchId() {
        ScreenResponse response = service.listTransactions("ABC123", new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.ERROR);
        assertThat(response.getMessage()).isEqualTo(TransactionListService.MSG_TRAN_ID_NUMERIC);
    }

    @Test
    void listTransactionsHandlesEmptyDataset() {
        when(transactionRepository.findByTranIdGreaterThanEqualOrderByTranIdAsc(eq("9999999999999999"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        ScreenResponse response = service.listTransactions("9999999999999999", new CardDemoCommarea());

        assertThat(response.hasErrors()).isFalse();
        assertThat(response.getMessage()).isEqualTo(TransactionListService.MSG_AT_TOP);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageForwardAdvancesToPageTwoAndDetectsBottom() {
        // Anchor is 0000000000000010; repo returns anchor + 5 remaining rows
        List<TransactionEntity> raw = buildTransactions(10, 15);
        when(transactionRepository.findByTranIdGreaterThanEqualOrderByTranIdAsc(eq("0000000000000010"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(raw));

        CardDemoCommarea commarea = new CardDemoCommarea();
        ScreenResponse response = service.pageForward("0000000000000010", 1, true, commarea);

        assertThat(response.getMessage()).isEqualTo(TransactionListService.MSG_REACHED_BOTTOM);
        PagingResult<TransactionListRow> page = (PagingResult<TransactionListRow>) response.getFields().get("page");
        assertThat(page.pageNumber()).isEqualTo(2);
        assertThat(page.items()).hasSize(5);
        assertThat(page.firstKey()).isEqualTo("0000000000000011");
        assertThat(page.lastKey()).isEqualTo("0000000000000015");
        assertThat(page.hasNext()).isFalse();
        assertThat(page.hasPrevious()).isTrue();
    }

    @Test
    void pageForwardAtBottomReturnsAlreadyAtBottomMessage() {
        ScreenResponse response = service.pageForward("0000000000000015", 2, false, new CardDemoCommarea());

        assertThat(response.getMessage()).isEqualTo(TransactionListService.MSG_ALREADY_BOTTOM);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageBackwardReturnsPreviousTenRowsInAscendingOrder() {
        // Anchor is 0000000000000011; repo returns descending 11..1
        List<TransactionEntity> desc = new ArrayList<>(buildTransactions(1, 11));
        Collections.reverse(desc);
        when(transactionRepository.findByTranIdLessThanEqualOrderByTranIdDesc(eq("0000000000000011"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(desc));

        ScreenResponse response = service.pageBackward("0000000000000011", 2, new CardDemoCommarea());

        PagingResult<TransactionListRow> page = (PagingResult<TransactionListRow>) response.getFields().get("page");
        assertThat(page.pageNumber()).isEqualTo(1);
        assertThat(page.items()).hasSize(10);
        assertThat(page.firstKey()).isEqualTo("0000000000000001");
        assertThat(page.lastKey()).isEqualTo("0000000000000010");
        assertThat(page.hasNext()).isTrue();
    }

    @Test
    void pageBackwardAtTopReturnsAlreadyAtTopMessage() {
        ScreenResponse response = service.pageBackward("0000000000000001", 1, new CardDemoCommarea());

        assertThat(response.getMessage()).isEqualTo(TransactionListService.MSG_ALREADY_TOP);
    }

    @Test
    void selectTransactionWithSTransitionsToViewScreen() {
        CardDemoCommarea commarea = new CardDemoCommarea();
        ScreenResponse response = service.selectTransaction("s", "0000000000000003", commarea);

        assertThat(response.getNextScreen()).isEqualTo("COTRN01C");
        assertThat(response.getCommarea().getToProgram()).isEqualTo("COTRN01C");
        assertThat(response.getCommarea().getFromProgram()).isEqualTo("COTRN00C");
        assertThat(response.getCommarea().getScreenDataValue(TransactionListService.COMMAREA_SELECTED_TRAN_ID))
                .isEqualTo("0000000000000003");
    }

    @Test
    void selectTransactionWithInvalidFlagReturnsError() {
        ScreenResponse response = service.selectTransaction("X", "0000000000000003", new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getNextScreen()).isEqualTo("COTRN00C");
        assertThat(response.getMessage()).isEqualTo(TransactionListService.MSG_INVALID_SELECTION);
    }

    @Test
    void returnToMenuTransitionsToComen01c() {
        ScreenResponse response = service.returnToMenu(new CardDemoCommarea());
        assertThat(response.getNextScreen()).isEqualTo("COMEN01C");
        assertThat(response.getCommarea().getToProgram()).isEqualTo("COMEN01C");
    }

    private static List<TransactionEntity> buildTransactions(int from, int toInclusive) {
        List<TransactionEntity> list = new ArrayList<>();
        for (int i = from; i <= toInclusive; i++) {
            TransactionEntity e = new TransactionEntity();
            e.setTranId(String.format("%016d", i));
            e.setTranCardNum("4000123456789012");
            e.setTranTypeCd("01");
            e.setTranCatCd(1001);
            e.setTranSource("POS");
            e.setTranDesc("Transaction description number " + i + " with extra length");
            e.setTranAmt(BigDecimal.valueOf(i * 10L).setScale(2));
            e.setTranOrigTs("2026-07-15-10.30.00.000000");
            e.setTranProcTs("2026-07-15-10.31.00.000000");
            e.setTranMerchantId(100000L + i);
            e.setTranMerchantName("Merchant " + i);
            e.setTranMerchantCity("New York");
            e.setTranMerchantZip("10001");
            list.add(e);
        }
        return list;
    }
}
