package com.carddemo.online.transactions.service;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.online.transactions.dto.TransactionDetailDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Spring service port of {@code COTRN01C.cbl} (View Transaction, CICS Tran {@code CT01}).
 */
@Service
@Transactional(readOnly = true)
public class TransactionViewService {

    public static final String SCREEN_VIEW = "COTRN01C";
    public static final String SCREEN_LIST = "COTRN00C";
    public static final String SCREEN_MAIN_MENU = CardDemoConstants.PGM_MAIN_MENU;

    public static final String MSG_TRAN_ID_EMPTY = "Tran ID can NOT be empty...";
    public static final String MSG_TRAN_NOT_FOUND = "Transaction ID NOT found...";

    private final TransactionRepository transactionRepository;

    public TransactionViewService(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    /**
     * Looks up a single transaction by its 16-character {@code TRAN-ID}
     * ({@code PROCESS-ENTER-KEY} + {@code READ-TRANSACT-FILE} in {@code COTRN01C}).
     */
    public ScreenResponse viewTransaction(String tranId, CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea != null ? commarea : new CardDemoCommarea();
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        String trimmed = TransactionFormatting.trimToEmpty(tranId);
        if (trimmed.isEmpty()) {
            return ScreenResponse.builder(SCREEN_VIEW)
                    .message(MSG_TRAN_ID_EMPTY)
                    .messageSeverity(MessageSeverity.ERROR)
                    .fieldError("tranId", MSG_TRAN_ID_EMPTY, "REQUIRED")
                    .commarea(state)
                    .build();
        }

        Optional<TransactionEntity> found = transactionRepository.findById(trimmed);
        if (found.isEmpty()) {
            return ScreenResponse.builder(SCREEN_VIEW)
                    .message(MSG_TRAN_NOT_FOUND)
                    .messageSeverity(MessageSeverity.ERROR)
                    .fieldError("tranId", MSG_TRAN_NOT_FOUND, "NOT_FOUND")
                    .field("searchTranId", trimmed)
                    .commarea(state)
                    .build();
        }

        TransactionDetailDto detail = toDetailDto(found.get());
        return ScreenResponse.builder(SCREEN_VIEW)
                .message("")
                .messageSeverity(MessageSeverity.INFO)
                .field("searchTranId", trimmed)
                .field("transaction", detail)
                .commarea(state)
                .build();
    }

    /**
     * PF4 — Clear current screen ({@code CLEAR-CURRENT-SCREEN}).
     */
    public ScreenResponse clearScreen(CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea != null ? commarea : new CardDemoCommarea();
        state.getScreenData().remove(TransactionListService.COMMAREA_SELECTED_TRAN_ID);
        return ScreenResponse.builder(SCREEN_VIEW)
                .message("")
                .messageSeverity(MessageSeverity.INFO)
                .field("searchTranId", "")
                .commarea(state)
                .build();
    }

    /**
     * PF5 — Browse transactions ({@code COTRN00C}).
     */
    public ScreenResponse browseTransactions(CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea != null ? commarea : new CardDemoCommarea();
        state.setFromTranId(CardDemoConstants.TRAN_TRAN_VIEW);
        state.setFromProgram(SCREEN_VIEW);
        state.setToTranId(CardDemoConstants.TRAN_TRAN_LIST);
        state.setToProgram(SCREEN_LIST);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);
        return ScreenResponse.ok(SCREEN_LIST, state);
    }

    /**
     * PF3 — Return to calling program ({@code CDEMO-FROM-PROGRAM}) or {@code COMEN01C}.
     */
    public ScreenResponse returnToPrevious(CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea != null ? commarea : new CardDemoCommarea();
        String targetProgram = TransactionFormatting.isBlank(state.getFromProgram())
                ? SCREEN_MAIN_MENU
                : state.getFromProgram().trim();
        state.setFromTranId(CardDemoConstants.TRAN_TRAN_VIEW);
        state.setFromProgram(SCREEN_VIEW);
        state.setToProgram(targetProgram);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);
        return ScreenResponse.ok(targetProgram, state);
    }

    public static TransactionDetailDto toDetailDto(TransactionEntity e) {
        return new TransactionDetailDto(
                e.getTranId(),
                e.getTranCardNum(),
                e.getTranTypeCd(),
                e.getTranCatCd(),
                e.getTranSource(),
                e.getTranAmt(),
                TransactionFormatting.formatCobolAmount(e.getTranAmt()),
                e.getTranDesc(),
                e.getTranOrigTs(),
                e.getTranProcTs(),
                e.getTranMerchantId(),
                e.getTranMerchantName(),
                e.getTranMerchantCity(),
                e.getTranMerchantZip()
        );
    }
}
