package com.carddemo.online.transactions.service;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.online.transactions.dto.TransactionDetailDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionViewServiceTest {

    @Mock
    private TransactionRepository transactionRepository;

    private TransactionViewService service;

    @BeforeEach
    void setUp() {
        service = new TransactionViewService(transactionRepository);
    }

    @Test
    void viewTransactionReturnsFullDetailWhenFound() {
        TransactionEntity entity = new TransactionEntity();
        entity.setTranId("0000000000000042");
        entity.setTranCardNum("4000123456789012");
        entity.setTranTypeCd("01");
        entity.setTranCatCd(1005);
        entity.setTranSource("ONLINE");
        entity.setTranAmt(new BigDecimal("-125.50"));
        entity.setTranDesc("Refund - Coffee Roasters");
        entity.setTranOrigTs("2026-08-01");
        entity.setTranProcTs("2026-08-02");
        entity.setTranMerchantId(987654321L);
        entity.setTranMerchantName("Blue Bottle");
        entity.setTranMerchantCity("San Francisco");
        entity.setTranMerchantZip("94107");

        when(transactionRepository.findById("0000000000000042")).thenReturn(Optional.of(entity));

        ScreenResponse response = service.viewTransaction("0000000000000042", new CardDemoCommarea());

        assertThat(response.hasErrors()).isFalse();
        assertThat(response.getNextScreen()).isEqualTo("COTRN01C");
        TransactionDetailDto detail = (TransactionDetailDto) response.getFields().get("transaction");
        assertThat(detail).isNotNull();
        assertThat(detail.tranId()).isEqualTo("0000000000000042");
        assertThat(detail.cardNum()).isEqualTo("4000123456789012");
        assertThat(detail.formattedAmt()).isEqualTo("-00000125.50");
        assertThat(detail.merchantName()).isEqualTo("Blue Bottle");
    }

    @Test
    void viewTransactionRejectsEmptyTranId() {
        ScreenResponse response = service.viewTransaction("   ", new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.ERROR);
        assertThat(response.getMessage()).isEqualTo(TransactionViewService.MSG_TRAN_ID_EMPTY);
    }

    @Test
    void viewTransactionReturnsNotFoundMessageWhenMissing() {
        when(transactionRepository.findById("0000000000009999")).thenReturn(Optional.empty());

        ScreenResponse response = service.viewTransaction("0000000000009999", new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getMessage()).isEqualTo(TransactionViewService.MSG_TRAN_NOT_FOUND);
    }

    @Test
    void pf4ClearPf5BrowseAndPf3ReturnBehavePerCobol() {
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setFromProgram("COTRN00C");
        commarea.putScreenData(TransactionListService.COMMAREA_SELECTED_TRAN_ID, "0000000000000042");

        ScreenResponse cleared = service.clearScreen(commarea);
        assertThat(cleared.getFields().get("searchTranId")).isEqualTo("");
        assertThat(commarea.getScreenDataValue(TransactionListService.COMMAREA_SELECTED_TRAN_ID)).isNull();

        ScreenResponse back = service.returnToPrevious(commarea);
        assertThat(back.getNextScreen()).isEqualTo("COTRN00C");

        ScreenResponse browse = service.browseTransactions(new CardDemoCommarea());
        assertThat(browse.getNextScreen()).isEqualTo("COTRN00C");

        ScreenResponse defaultBack = service.returnToPrevious(new CardDemoCommarea());
        assertThat(defaultBack.getNextScreen()).isEqualTo("COMEN01C");
    }
}
