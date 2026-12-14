package com.carddemo.online.cards.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenFieldError;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.online.cards.model.CardDetailDto;
import com.carddemo.online.cards.model.CardDetailRequest;
import com.carddemo.online.cards.model.CardScreenConstants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Spring service porting {@code COCRDSLC.cbl} (Credit Card Detail View, transaction {@code CCDL}).
 * Handles direct XCTL entry from {@code COCRDLIC}, manual Account+Card lookup with exact
 * COBOL validation messages, and PF3 return to caller or main menu.
 */
@Service
@Transactional(readOnly = true)
public class CardDetailService {

    private final CardRepository cardRepository;
    private final CardDemoClock clock;

    public CardDetailService(CardRepository cardRepository, CardDemoClock clock) {
        this.cardRepository = cardRepository;
        this.clock = clock;
    }

    /**
     * Initial screen entry (GET /ui/cocrdsl).
     * When coming from {@code COCRDLIC} with pre-selected keys in COMMAREA, immediately
     * fetches and renders card details; otherwise prompts for Account and Card Number.
     */
    public ScreenResponse openScreen(CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        boolean fromCardList = CardScreenConstants.PGM_CARD_LIST.equals(state.getFromProgram())
                && state.getAcctId() != null && !state.getAcctId().isBlank()
                && state.getCardNum() != null && !state.getCardNum().isBlank();

        state.setToTranId(CardScreenConstants.TRAN_CARD_VIEW);
        state.setToProgram(CardScreenConstants.PGM_CARD_VIEW);
        state.setLastMapset(CardScreenConstants.MAPSET_CARD_VIEW);
        state.setLastMap(CardScreenConstants.MAP_CARD_VIEW);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        if (fromCardList) {
            return lookupCard(state.getAcctId(), state.getCardNum(), state);
        }

        return buildBaseResponse(CardScreenConstants.SCREEN_CARD_VIEW, state)
                .message(CardScreenConstants.MSG_PROMPT_FOR_INPUT)
                .messageSeverity(MessageSeverity.INFO)
                .field("acctId", "")
                .field("cardNum", "")
                .field("infoMessage", CardScreenConstants.MSG_PROMPT_FOR_INPUT)
                .build();
    }

    /**
     * Processes ENTER search or PF3 exit on {@code COCRDSLC}.
     */
    public ScreenResponse process(CardDetailRequest request, CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        CardDetailRequest req = request == null
                ? new CardDetailRequest("", "", CardScreenConstants.AID_ENTER)
                : request;

        if (CardScreenConstants.AID_PF3.equals(req.normalizedAction())) {
            return exitScreen(state);
        }

        return lookupCard(req.acctId(), req.cardNum(), state);
    }

    /**
     * Stateless lookup helper for REST {@code GET /api/cards/{cardNum}?acctId=...}.
     */
    public ScreenResponse findByCardNum(String rawCardNum, String rawOptionalAcctId) {
        CardDemoCommarea state = new CardDemoCommarea();
        CardInputValidator.CardNumValidationResult cardValidation =
                CardInputValidator.validateCardNumber(rawCardNum, true);
        if (!cardValidation.isValid()) {
            return buildBaseResponse(CardScreenConstants.SCREEN_CARD_VIEW, state)
                    .message(cardValidation.errorMessage())
                    .messageSeverity(MessageSeverity.ERROR)
                    .fieldError("cardNum", cardValidation.errorMessage(), "CARD_INVALID")
                    .field("cardNum", rawCardNum == null ? "" : rawCardNum.trim())
                    .build();
        }

        Long expectedAcctId = null;
        if (rawOptionalAcctId != null && !rawOptionalAcctId.isBlank()) {
            CardInputValidator.AccountValidationResult acctValidation =
                    CardInputValidator.validateAccountId(rawOptionalAcctId, false);
            if (acctValidation.isInvalid()) {
                return buildBaseResponse(CardScreenConstants.SCREEN_CARD_VIEW, state)
                        .message(acctValidation.errorMessage())
                        .messageSeverity(MessageSeverity.ERROR)
                        .fieldError("acctId", acctValidation.errorMessage(), "ACCT_INVALID")
                        .field("acctId", rawOptionalAcctId.trim())
                        .field("cardNum", cardValidation.normalizedCardNum())
                        .build();
            }
            expectedAcctId = acctValidation.acctId();
        }

        Optional<CardEntity> found = cardRepository.findById(cardValidation.normalizedCardNum());
        if (found.isEmpty() || (expectedAcctId != null && !expectedAcctId.equals(found.get().getAcctId()))) {
            return buildBaseResponse(CardScreenConstants.SCREEN_CARD_VIEW, state)
                    .message(CardScreenConstants.MSG_DID_NOT_FIND_ACCTCARD)
                    .messageSeverity(MessageSeverity.ERROR)
                    .field("acctId", rawOptionalAcctId == null ? "" : rawOptionalAcctId.trim())
                    .field("cardNum", cardValidation.normalizedCardNum())
                    .build();
        }

        CardDetailDto dto = CardDetailDto.fromEntity(found.get());
        return buildBaseResponse(CardScreenConstants.SCREEN_CARD_VIEW, state)
                .message(CardScreenConstants.MSG_DETAIL_DISPLAYING)
                .messageSeverity(MessageSeverity.INFO)
                .field("acctId", dto.acctId())
                .field("cardNum", dto.cardNum())
                .field("card", dto)
                .field("infoMessage", CardScreenConstants.MSG_DETAIL_DISPLAYING)
                .build();
    }

    private ScreenResponse lookupCard(String rawAcctId, String rawCardNum, CardDemoCommarea state) {
        CardInputValidator.AccountValidationResult acctValidation =
                CardInputValidator.validateAccountId(rawAcctId, true);
        CardInputValidator.CardNumValidationResult cardValidation =
                CardInputValidator.validateCardNumber(rawCardNum, true);

        List<ScreenFieldError> fieldErrors = new ArrayList<>();
        String errorMessage = null;

        if (acctValidation.isBlank() && cardValidation.isBlank()) {
            errorMessage = CardScreenConstants.MSG_NO_INPUT_RECEIVED;
            fieldErrors.add(new ScreenFieldError("acctId", CardScreenConstants.MSG_ACCT_NOT_PROVIDED, "ACCT_REQUIRED"));
            fieldErrors.add(new ScreenFieldError("cardNum", CardScreenConstants.MSG_CARD_NOT_PROVIDED, "CARD_REQUIRED"));
        } else {
            if (!acctValidation.isValid()) {
                errorMessage = acctValidation.errorMessage();
                fieldErrors.add(new ScreenFieldError("acctId", acctValidation.errorMessage(), "ACCT_INVALID"));
            }
            if (!cardValidation.isValid()) {
                if (errorMessage == null) {
                    errorMessage = cardValidation.errorMessage();
                }
                fieldErrors.add(new ScreenFieldError("cardNum", cardValidation.errorMessage(), "CARD_INVALID"));
            }
        }

        if (errorMessage != null) {
            return buildBaseResponse(CardScreenConstants.SCREEN_CARD_VIEW, state)
                    .message(errorMessage)
                    .messageSeverity(MessageSeverity.ERROR)
                    .fieldErrors(fieldErrors)
                    .field("acctId", rawAcctId == null ? "" : rawAcctId.trim())
                    .field("cardNum", rawCardNum == null ? "" : rawCardNum.trim())
                    .field("infoMessage", CardScreenConstants.MSG_PROMPT_FOR_INPUT)
                    .build();
        }

        Optional<CardEntity> found = cardRepository.findById(cardValidation.normalizedCardNum());
        if (found.isEmpty() || !acctValidation.acctId().equals(found.get().getAcctId())) {
            return buildBaseResponse(CardScreenConstants.SCREEN_CARD_VIEW, state)
                    .message(CardScreenConstants.MSG_DID_NOT_FIND_ACCTCARD)
                    .messageSeverity(MessageSeverity.ERROR)
                    .field("acctId", acctValidation.normalizedAcctId())
                    .field("cardNum", cardValidation.normalizedCardNum())
                    .field("infoMessage", CardScreenConstants.MSG_PROMPT_FOR_INPUT)
                    .build();
        }

        CardDetailDto detail = CardDetailDto.fromEntity(found.get());
        state.setAcctId(detail.acctId());
        state.setCardNum(detail.cardNum());
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        return buildBaseResponse(CardScreenConstants.SCREEN_CARD_VIEW, state)
                .message(CardScreenConstants.MSG_DETAIL_DISPLAYING)
                .messageSeverity(MessageSeverity.INFO)
                .field("acctId", detail.acctId())
                .field("cardNum", detail.cardNum())
                .field("card", detail)
                .field("infoMessage", CardScreenConstants.MSG_DETAIL_DISPLAYING)
                .build();
    }

    private ScreenResponse exitScreen(CardDemoCommarea state) {
        boolean returnToList = CardScreenConstants.PGM_CARD_LIST.equals(state.getFromProgram());
        String nextTranId = returnToList ? CardScreenConstants.TRAN_CARD_LIST : CardDemoConstants.TRAN_MAIN_MENU;
        String nextProgram = returnToList ? CardScreenConstants.PGM_CARD_LIST : CardDemoConstants.PGM_MAIN_MENU;
        String nextScreen = returnToList ? CardScreenConstants.SCREEN_CARD_LIST : CardScreenConstants.SCREEN_MAIN_MENU;

        state.setFromTranId(CardScreenConstants.TRAN_CARD_VIEW);
        state.setFromProgram(CardScreenConstants.PGM_CARD_VIEW);
        state.setToTranId(nextTranId);
        state.setToProgram(nextProgram);
        state.setLastMapset(CardScreenConstants.MAPSET_CARD_VIEW);
        state.setLastMap(CardScreenConstants.MAP_CARD_VIEW);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);

        return buildBaseResponse(nextScreen, state)
                .message(CardScreenConstants.MSG_EXIT)
                .messageSeverity(MessageSeverity.INFO)
                .build();
    }

    private ScreenResponse.Builder buildBaseResponse(String nextScreen, CardDemoCommarea state) {
        return ScreenResponse.builder(nextScreen)
                .commarea(state)
                .field("tranId", CardScreenConstants.TRAN_CARD_VIEW)
                .field("programName", CardScreenConstants.PGM_CARD_VIEW)
                .field("title01", CardDemoConstants.TITLE_01_TRIMMED)
                .field("title02", CardDemoConstants.TITLE_02_TRIMMED)
                .field("currentDate", clock.formattedDateMmDdYy())
                .field("currentTime", clock.formattedTimeHhMmSs());
    }

    private static CardDemoCommarea ensureCommarea(CardDemoCommarea commarea) {
        return commarea != null ? commarea : new CardDemoCommarea();
    }
}
