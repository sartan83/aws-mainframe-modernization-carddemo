package com.carddemo.online.cards.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.PagingResult;
import com.carddemo.common.ScreenFieldError;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.online.cards.model.CardDetailDto;
import com.carddemo.online.cards.model.CardListRequest;
import com.carddemo.online.cards.model.CardScreenConstants;
import com.carddemo.online.cards.model.CardSummaryDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Spring service porting {@code COCRDLIC.cbl} (Credit Card List, transaction {@code CCLI}).
 * Supports 7-row paging (PF7/PF8), optional 11-digit account ID and 16-digit card number
 * filters, S (view detail) and U (update) line actions, and PF3 exit to main menu.
 */
@Service
@Transactional(readOnly = true)
public class CardListService {

    private static final Sort SORT_BY_CARD_NUM = Sort.by(Sort.Direction.ASC, "cardNum");

    private final CardRepository cardRepository;
    private final CardDemoClock clock;

    public CardListService(CardRepository cardRepository, CardDemoClock clock) {
        this.cardRepository = cardRepository;
        this.clock = clock;
    }

    public ScreenResponse openScreen(CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        String initialAcctFilter = "";
        if (!CardScreenConstants.PGM_CARD_LIST.equals(state.getFromProgram())
                && state.getAcctId() != null
                && !state.getAcctId().isBlank()
                && !CardInputValidator.isAllZeros(state.getAcctId().trim())) {
            initialAcctFilter = state.getAcctId().trim();
        }
        state.setFromTranId(CardScreenConstants.TRAN_CARD_LIST);
        state.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
        state.setToTranId(CardScreenConstants.TRAN_CARD_LIST);
        state.setToProgram(CardScreenConstants.PGM_CARD_LIST);
        state.setLastMapset(CardScreenConstants.MAPSET_CARD_LIST);
        state.setLastMap(CardScreenConstants.MAP_CARD_LIST);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);
        state.putScreenData(CardScreenConstants.KEY_LIST_PAGE_NUMBER, 1);
        state.putScreenData(CardScreenConstants.KEY_LIST_LAST_PAGE_SHOWN, false);
        state.putScreenData(CardScreenConstants.KEY_LIST_NEXT_PAGE_EXISTS, false);
        state.putScreenData(CardScreenConstants.KEY_LIST_ACCT_FILTER, initialAcctFilter);
        state.putScreenData(CardScreenConstants.KEY_LIST_CARD_FILTER, "");

        return process(CardListRequest.filter(initialAcctFilter, "", 1), state);
    }

    public ScreenResponse process(CardListRequest request, CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        CardListRequest req = request == null ? CardListRequest.initial() : request;
        String action = req.normalizedAction();

        // PF3 -> Exit to Main Menu (COMEN01C)
        if (CardScreenConstants.AID_PF3.equals(action)) {
            state.setFromTranId(CardScreenConstants.TRAN_CARD_LIST);
            state.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
            state.setLastMapset(CardScreenConstants.MAPSET_CARD_LIST);
            state.setLastMap(CardScreenConstants.MAP_CARD_LIST);
            state.setToTranId(CardDemoConstants.TRAN_MAIN_MENU);
            state.setToProgram(CardDemoConstants.PGM_MAIN_MENU);
            state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);
            return buildBaseResponse(CardScreenConstants.SCREEN_MAIN_MENU, state)
                    .message(CardScreenConstants.MSG_LIST_EXIT)
                    .messageSeverity(MessageSeverity.INFO)
                    .build();
        }

        // Validate optional filters (2210-EDIT-ACCOUNT, 2220-EDIT-CARD)
        CardInputValidator.AccountValidationResult acctValidation =
                CardInputValidator.validateAccountId(req.acctId(), false);
        CardInputValidator.CardNumValidationResult cardValidation =
                CardInputValidator.validateCardNumber(req.cardNum(), false);

        List<ScreenFieldError> fieldErrors = new ArrayList<>();
        String errorMessage = null;

        if (acctValidation.isInvalid()) {
            fieldErrors.add(new ScreenFieldError("acctId", acctValidation.errorMessage(), "ACCT_INVALID"));
            errorMessage = acctValidation.errorMessage();
        }
        if (cardValidation.isInvalid()) {
            fieldErrors.add(new ScreenFieldError("cardNum", cardValidation.errorMessage(), "CARD_INVALID"));
            if (errorMessage == null) {
                errorMessage = cardValidation.errorMessage();
            }
        }

        String normalizedAcctFilter = acctValidation.isValid() ? acctValidation.normalizedAcctId() : "";
        String normalizedCardFilter = cardValidation.isValid() ? cardValidation.normalizedCardNum() : "";

        // If filter inputs are invalid, return immediately with protected select rows
        if (errorMessage != null) {
            int currentPage = resolveCurrentPage(req, state);
            return buildBaseResponse(CardScreenConstants.SCREEN_CARD_LIST, state)
                    .message(errorMessage)
                    .messageSeverity(MessageSeverity.ERROR)
                    .fieldErrors(fieldErrors)
                    .field("acctId", req.acctId() == null ? "" : req.acctId().trim())
                    .field("cardNum", req.cardNum() == null ? "" : req.cardNum().trim())
                    .field("page", PagingResult.<CardSummaryDto>empty(CardScreenConstants.LIST_PAGE_SIZE))
                    .field("pageNumber", currentPage)
                    .field("protectSelectRows", true)
                    .field("infoMessage", "")
                    .build();
        }

        String prevAcctFilter = Objects.toString(state.getScreenDataValue(CardScreenConstants.KEY_LIST_ACCT_FILTER), "");
        String prevCardFilter = Objects.toString(state.getScreenDataValue(CardScreenConstants.KEY_LIST_CARD_FILTER), "");
        boolean filtersChanged = !normalizedAcctFilter.equals(prevAcctFilter)
                || !normalizedCardFilter.equals(prevCardFilter);

        int currentPage = resolveCurrentPage(req, state);
        if (filtersChanged) {
            currentPage = 1;
            state.putScreenData(CardScreenConstants.KEY_LIST_LAST_PAGE_SHOWN, false);
        }

        // Check line selections on ENTER when filters did not change
        if (CardScreenConstants.AID_ENTER.equals(action) && !req.rowSelections().isEmpty() && !filtersChanged) {
            PagingResult<CardSummaryDto> currentRowsPage = fetchPage(acctValidation.acctId(), normalizedCardFilter, currentPage);
            int effectiveRowCount = req.displayedCardNums().isEmpty()
                    ? currentRowsPage.items().size()
                    : req.displayedCardNums().size();

            CardInputValidator.LineActionValidationResult lineResult =
                    CardInputValidator.validateLineActions(req.rowSelections(), effectiveRowCount);

            if (!lineResult.valid()) {
                Set<Integer> errorIdxSet = new HashSet<>(lineResult.errorRowIndices());
                List<CardSummaryDto> annotatedRows = annotateSelections(
                        currentRowsPage.items(), req.rowSelections(), errorIdxSet);
                PagingResult<CardSummaryDto> annotatedPage = new PagingResult<>(
                        annotatedRows,
                        currentRowsPage.pageNumber(),
                        currentRowsPage.pageSize(),
                        currentRowsPage.totalItems(),
                        currentRowsPage.hasPrevious(),
                        currentRowsPage.hasNext(),
                        currentRowsPage.firstKey(),
                        currentRowsPage.lastKey());

                List<ScreenFieldError> rowErrors = new ArrayList<>();
                for (Integer idx : lineResult.errorRowIndices()) {
                    rowErrors.add(new ScreenFieldError("rowSelection[" + idx + "]", lineResult.errorMessage(), "INVALID_ACTION"));
                }

                return buildBaseResponse(CardScreenConstants.SCREEN_CARD_LIST, state)
                        .message(lineResult.errorMessage())
                        .messageSeverity(MessageSeverity.ERROR)
                        .fieldErrors(rowErrors)
                        .field("acctId", normalizedAcctFilter)
                        .field("cardNum", normalizedCardFilter)
                        .field("page", annotatedPage)
                        .field("pageNumber", annotatedPage.pageNumber())
                        .field("protectSelectRows", false)
                        .field("infoMessage", CardScreenConstants.MSG_LIST_INFORM_ACTIONS)
                        .build();
            }

            if (lineResult.hasSelection()) {
                int idx = lineResult.selectedIndex();
                String selectedCardNum = idx < req.displayedCardNums().size()
                        ? req.displayedCardNums().get(idx)
                        : currentRowsPage.items().get(idx).cardNum();
                String selectedAcctId = idx < req.displayedAcctIds().size()
                        ? req.displayedAcctIds().get(idx)
                        : currentRowsPage.items().get(idx).acctId();

                return buildSelectionTransition(lineResult.selectedAction(), selectedAcctId, selectedCardNum, state);
            }
        }

        // Paging transitions (PF7 / PF8 / ENTER)
        boolean prevNextPageExists = Boolean.TRUE.equals(state.getScreenDataValue(CardScreenConstants.KEY_LIST_NEXT_PAGE_EXISTS));
        int targetPage = currentPage;
        String pagingError = null;

        if (CardScreenConstants.AID_PF7.equals(action)) {
            if (currentPage <= 1) {
                targetPage = 1;
                pagingError = CardScreenConstants.MSG_LIST_NO_PREV_PAGES;
            } else {
                targetPage = currentPage - 1;
                state.putScreenData(CardScreenConstants.KEY_LIST_LAST_PAGE_SHOWN, false);
            }
        } else if (CardScreenConstants.AID_PF8.equals(action)) {
            PagingResult<CardSummaryDto> probe = fetchPage(acctValidation.acctId(), normalizedCardFilter, currentPage);
            if (!probe.hasNext() && !prevNextPageExists) {
                targetPage = currentPage;
                pagingError = CardScreenConstants.MSG_LIST_NO_MORE_PAGES;
                state.putScreenData(CardScreenConstants.KEY_LIST_LAST_PAGE_SHOWN, true);
            } else if (!probe.hasNext()) {
                targetPage = currentPage;
                pagingError = CardScreenConstants.MSG_LIST_NO_MORE_PAGES;
                state.putScreenData(CardScreenConstants.KEY_LIST_LAST_PAGE_SHOWN, true);
            } else {
                targetPage = currentPage + 1;
            }
        }

        PagingResult<CardSummaryDto> resultPage = fetchPage(acctValidation.acctId(), normalizedCardFilter, targetPage);

        // Update COMMAREA paging cursor state
        state.setFromTranId(CardScreenConstants.TRAN_CARD_LIST);
        state.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
        state.setToTranId(CardScreenConstants.TRAN_CARD_LIST);
        state.setToProgram(CardScreenConstants.PGM_CARD_LIST);
        state.setLastMapset(CardScreenConstants.MAPSET_CARD_LIST);
        state.setLastMap(CardScreenConstants.MAP_CARD_LIST);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);
        state.setAcctId(normalizedAcctFilter);
        state.setCardNum(normalizedCardFilter);
        state.putScreenData(CardScreenConstants.KEY_LIST_PAGE_NUMBER, resultPage.pageNumber());
        state.putScreenData(CardScreenConstants.KEY_LIST_NEXT_PAGE_EXISTS, resultPage.hasNext());
        state.putScreenData(CardScreenConstants.KEY_LIST_LAST_PAGE_SHOWN, !resultPage.hasNext());
        state.putScreenData(CardScreenConstants.KEY_LIST_FIRST_CARD_NUM, resultPage.firstKey());
        state.putScreenData(CardScreenConstants.KEY_LIST_LAST_CARD_NUM, resultPage.lastKey());
        state.putScreenData(CardScreenConstants.KEY_LIST_ACCT_FILTER, normalizedAcctFilter);
        state.putScreenData(CardScreenConstants.KEY_LIST_CARD_FILTER, normalizedCardFilter);

        if (resultPage.isEmpty()) {
            return buildBaseResponse(CardScreenConstants.SCREEN_CARD_LIST, state)
                    .message(CardScreenConstants.MSG_LIST_NO_RECORDS_FOUND)
                    .messageSeverity(MessageSeverity.ERROR)
                    .field("acctId", normalizedAcctFilter)
                    .field("cardNum", normalizedCardFilter)
                    .field("page", resultPage)
                    .field("pageNumber", resultPage.pageNumber())
                    .field("protectSelectRows", true)
                    .field("infoMessage", "")
                    .build();
        }

        if (pagingError != null) {
            return buildBaseResponse(CardScreenConstants.SCREEN_CARD_LIST, state)
                    .message(pagingError)
                    .messageSeverity(MessageSeverity.ERROR)
                    .field("acctId", normalizedAcctFilter)
                    .field("cardNum", normalizedCardFilter)
                    .field("page", resultPage)
                    .field("pageNumber", resultPage.pageNumber())
                    .field("protectSelectRows", false)
                    .field("infoMessage", CardScreenConstants.MSG_LIST_INFORM_ACTIONS)
                    .build();
        }

        return buildBaseResponse(CardScreenConstants.SCREEN_CARD_LIST, state)
                .message(CardScreenConstants.MSG_LIST_INFORM_ACTIONS)
                .messageSeverity(MessageSeverity.INFO)
                .field("acctId", normalizedAcctFilter)
                .field("cardNum", normalizedCardFilter)
                .field("page", resultPage)
                .field("pageNumber", resultPage.pageNumber())
                .field("protectSelectRows", false)
                .field("infoMessage", CardScreenConstants.MSG_LIST_INFORM_ACTIONS)
                .build();
    }

    private PagingResult<CardSummaryDto> fetchPage(Long acctId, String cardNum, int pageNumber) {
        int safePage = Math.max(1, pageNumber);
        int pageSize = CardScreenConstants.LIST_PAGE_SIZE;

        if (cardNum != null && !cardNum.isEmpty()) {
            Optional<CardEntity> found = cardRepository.findById(cardNum)
                    .filter(card -> acctId == null || acctId.equals(card.getAcctId()));
            if (found.isEmpty()) {
                return PagingResult.empty(pageSize);
            }
            CardEntity entity = found.get();
            CardSummaryDto row = CardSummaryDto.of(
                    1, CardDetailDto.formatAcctId(entity.getAcctId()), entity.getCardNum(), entity.getActiveStatus());
            return PagingResult.of(List.of(row), 1, pageSize, 1L, entity.getCardNum(), entity.getCardNum());
        }

        PageRequest pageable = PageRequest.of(safePage - 1, pageSize, SORT_BY_CARD_NUM);
        Page<CardEntity> page = acctId != null
                ? cardRepository.findByAcctId(acctId, pageable)
                : cardRepository.findAll(pageable);

        if (page.isEmpty()) {
            return PagingResult.empty(pageSize);
        }

        List<CardEntity> content = page.getContent();
        List<CardSummaryDto> rows = new ArrayList<>(content.size());
        for (int i = 0; i < content.size(); i++) {
            CardEntity entity = content.get(i);
            rows.add(CardSummaryDto.of(
                    i + 1,
                    CardDetailDto.formatAcctId(entity.getAcctId()),
                    entity.getCardNum(),
                    entity.getActiveStatus()));
        }

        String firstKey = content.get(0).getCardNum();
        String lastKey = content.get(content.size() - 1).getCardNum();
        return PagingResult.of(rows, safePage, pageSize, page.getTotalElements(), firstKey, lastKey);
    }

    private ScreenResponse buildSelectionTransition(
            String selectedAction, String acctId, String cardNum, CardDemoCommarea state) {
        boolean isView = CardScreenConstants.SELECT_VIEW.equals(selectedAction);
        String nextTranId = isView ? CardScreenConstants.TRAN_CARD_VIEW : CardScreenConstants.TRAN_CARD_UPDATE;
        String nextProgram = isView ? CardScreenConstants.PGM_CARD_VIEW : CardScreenConstants.PGM_CARD_UPDATE;
        String nextScreen = isView ? CardScreenConstants.SCREEN_CARD_VIEW : CardScreenConstants.SCREEN_CARD_UPDATE;

        state.setFromTranId(CardScreenConstants.TRAN_CARD_LIST);
        state.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
        state.setLastMapset(CardScreenConstants.MAPSET_CARD_LIST);
        state.setLastMap(CardScreenConstants.MAP_CARD_LIST);
        state.setToTranId(nextTranId);
        state.setToProgram(nextProgram);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);
        state.setAcctId(acctId);
        state.setCardNum(cardNum);

        return buildBaseResponse(nextScreen, state)
                .message("")
                .messageSeverity(MessageSeverity.INFO)
                .field("selectedAction", selectedAction)
                .field("selectedAcctId", acctId)
                .field("selectedCardNum", cardNum)
                .build();
    }

    private static List<CardSummaryDto> annotateSelections(
            List<CardSummaryDto> rows, List<String> selections, Set<Integer> errorIndices) {
        List<CardSummaryDto> result = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            String sel = i < selections.size() ? selections.get(i) : "";
            result.add(rows.get(i).withSelection(sel, errorIndices.contains(i)));
        }
        return result;
    }

    private static int resolveCurrentPage(CardListRequest req, CardDemoCommarea state) {
        if (req.pageNumber() != null && req.pageNumber() >= 1) {
            return req.pageNumber();
        }
        Object saved = state.getScreenDataValue(CardScreenConstants.KEY_LIST_PAGE_NUMBER);
        if (saved instanceof Number num && num.intValue() >= 1) {
            return num.intValue();
        }
        return 1;
    }

    private ScreenResponse.Builder buildBaseResponse(String nextScreen, CardDemoCommarea state) {
        return ScreenResponse.builder(nextScreen)
                .commarea(state)
                .field("tranId", CardScreenConstants.TRAN_CARD_LIST)
                .field("programName", CardScreenConstants.PGM_CARD_LIST)
                .field("title01", CardDemoConstants.TITLE_01_TRIMMED)
                .field("title02", CardDemoConstants.TITLE_02_TRIMMED)
                .field("currentDate", clock.formattedDateMmDdYy())
                .field("currentTime", clock.formattedTimeHhMmSs());
    }

    private static CardDemoCommarea ensureCommarea(CardDemoCommarea commarea) {
        return commarea != null ? commarea : new CardDemoCommarea();
    }
}
