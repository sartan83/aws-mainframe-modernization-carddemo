package com.carddemo.online.transactions.service;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.PagingResult;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.online.transactions.dto.TransactionListRow;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Spring service port of {@code COTRN00C.cbl} (Transaction List, CICS Tran {@code CT00}).
 * Implements 10-row keyset paging (PF7 backward / PF8 forward), numeric Tran ID search,
 * and row selection ({@code S}/{@code s} -> {@code COTRN01C}).
 */
@Service
@Transactional(readOnly = true)
public class TransactionListService {

    public static final int PAGE_SIZE = 10;
    public static final String SCREEN_LIST = "COTRN00C";
    public static final String SCREEN_VIEW = "COTRN01C";
    public static final String SCREEN_MAIN_MENU = CardDemoConstants.PGM_MAIN_MENU;

    public static final String COMMAREA_FIRST_TRAN_ID = "ct00FirstTranId";
    public static final String COMMAREA_LAST_TRAN_ID = "ct00LastTranId";
    public static final String COMMAREA_PAGE_NUM = "ct00PageNum";
    public static final String COMMAREA_NEXT_PAGE = "ct00NextPage";
    public static final String COMMAREA_SELECTED_TRAN_ID = "ct01SelectedTranId";

    public static final String MSG_TRAN_ID_NUMERIC = "Tran ID must be Numeric ...";
    public static final String MSG_INVALID_SELECTION = "Invalid selection. Valid value is S";
    public static final String MSG_ALREADY_TOP = "You are already at the top of the page...";
    public static final String MSG_ALREADY_BOTTOM = "You are already at the bottom of the page...";
    public static final String MSG_REACHED_TOP = "You have reached the top of the page...";
    public static final String MSG_REACHED_BOTTOM = "You have reached the bottom of the page...";
    public static final String MSG_AT_TOP = "You are at the top of the page...";

    private final TransactionRepository transactionRepository;

    public TransactionListService(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    /**
     * Initial entry or Enter-key search ({@code PROCESS-ENTER-KEY} in {@code COTRN00C}).
     */
    public ScreenResponse listTransactions(String searchTranId, CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        String trimmedSearch = TransactionFormatting.trimToEmpty(searchTranId);

        if (!trimmedSearch.isEmpty() && !TransactionFormatting.isAllDigits(trimmedSearch)) {
            return ScreenResponse.builder(SCREEN_LIST)
                    .message(MSG_TRAN_ID_NUMERIC)
                    .messageSeverity(MessageSeverity.ERROR)
                    .fieldError("searchTranId", MSG_TRAN_ID_NUMERIC, "NUMERIC_REQUIRED")
                    .field("searchTranId", trimmedSearch)
                    .field("page", PagingResult.empty(PAGE_SIZE))
                    .commarea(state)
                    .build();
        }

        // Fetch PAGE_SIZE + 1 rows starting >= trimmedSearch to detect next-page availability
        List<TransactionEntity> fetched = transactionRepository
                .findByTranIdGreaterThanEqualOrderByTranIdAsc(trimmedSearch, PageRequest.of(0, PAGE_SIZE + 1))
                .getContent();

        if (fetched.isEmpty()) {
            updatePagingCommarea(state, null, null, 1, false);
            return ScreenResponse.builder(SCREEN_LIST)
                    .message(MSG_AT_TOP)
                    .messageSeverity(MessageSeverity.INFO)
                    .field("searchTranId", trimmedSearch)
                    .field("page", PagingResult.empty(PAGE_SIZE))
                    .commarea(state)
                    .build();
        }

        boolean hasNext = fetched.size() > PAGE_SIZE;
        List<TransactionEntity> pageEntities = hasNext ? fetched.subList(0, PAGE_SIZE) : fetched;
        List<TransactionListRow> rows = toRows(pageEntities);

        String firstKey = rows.getFirst().tranId();
        String lastKey = rows.getLast().tranId();
        int pageNum = 1;
        updatePagingCommarea(state, firstKey, lastKey, pageNum, hasNext);

        PagingResult<TransactionListRow> page = new PagingResult<>(
                rows, pageNum, PAGE_SIZE, rows.size() + (hasNext ? 1L : 0L), false, hasNext, firstKey, lastKey);

        String message = hasNext ? "" : MSG_REACHED_BOTTOM;
        return ScreenResponse.builder(SCREEN_LIST)
                .message(message)
                .messageSeverity(MessageSeverity.INFO)
                .field("searchTranId", "")
                .field("page", page)
                .commarea(state)
                .build();
    }

    /**
     * PF8 — Page Forward ({@code PROCESS-PF8-KEY} + {@code PROCESS-PAGE-FORWARD}).
     */
    public ScreenResponse pageForward(String lastTranId, int currentPageNum, boolean hasNextPage, CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        int effectivePage = currentPageNum > 0 ? currentPageNum : getIntScreenData(state, COMMAREA_PAGE_NUM, 1);
        boolean effectiveHasNext = hasNextPage || getBooleanScreenData(state, COMMAREA_NEXT_PAGE, false);
        String anchor = !TransactionFormatting.isBlank(lastTranId)
                ? lastTranId.trim()
                : getStringScreenData(state, COMMAREA_LAST_TRAN_ID);

        if (!effectiveHasNext || TransactionFormatting.isBlank(anchor)) {
            return ScreenResponse.builder(SCREEN_LIST)
                    .message(MSG_ALREADY_BOTTOM)
                    .messageSeverity(MessageSeverity.INFO)
                    .commarea(state)
                    .build();
        }

        // Fetch PAGE_SIZE + 2 starting >= anchor so we can skip anchor itself and still look ahead 1 row
        List<TransactionEntity> raw = transactionRepository
                .findByTranIdGreaterThanEqualOrderByTranIdAsc(anchor, PageRequest.of(0, PAGE_SIZE + 2))
                .getContent();

        List<TransactionEntity> afterAnchor = new ArrayList<>();
        for (TransactionEntity entity : raw) {
            if (entity.getTranId().compareTo(anchor) > 0) {
                afterAnchor.add(entity);
            }
        }

        if (afterAnchor.isEmpty()) {
            updatePagingCommarea(state,
                    getStringScreenData(state, COMMAREA_FIRST_TRAN_ID),
                    anchor,
                    effectivePage,
                    false);
            return ScreenResponse.builder(SCREEN_LIST)
                    .message(MSG_ALREADY_BOTTOM)
                    .messageSeverity(MessageSeverity.INFO)
                    .commarea(state)
                    .build();
        }

        boolean hasNext = afterAnchor.size() > PAGE_SIZE;
        List<TransactionEntity> pageEntities = hasNext ? afterAnchor.subList(0, PAGE_SIZE) : afterAnchor;
        List<TransactionListRow> rows = toRows(pageEntities);

        int nextPageNum = effectivePage + 1;
        String firstKey = rows.getFirst().tranId();
        String lastKey = rows.getLast().tranId();
        updatePagingCommarea(state, firstKey, lastKey, nextPageNum, hasNext);

        PagingResult<TransactionListRow> page = new PagingResult<>(
                rows, nextPageNum, PAGE_SIZE, (long) nextPageNum * PAGE_SIZE + (hasNext ? 1L : 0L),
                nextPageNum > 1, hasNext, firstKey, lastKey);

        String message = hasNext ? "" : MSG_REACHED_BOTTOM;
        return ScreenResponse.builder(SCREEN_LIST)
                .message(message)
                .messageSeverity(MessageSeverity.INFO)
                .field("searchTranId", "")
                .field("page", page)
                .commarea(state)
                .build();
    }

    /**
     * PF7 — Page Backward ({@code PROCESS-PF7-KEY} + {@code PROCESS-PAGE-BACKWARD}).
     */
    public ScreenResponse pageBackward(String firstTranId, int currentPageNum, CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        int effectivePage = currentPageNum > 0 ? currentPageNum : getIntScreenData(state, COMMAREA_PAGE_NUM, 1);
        String anchor = !TransactionFormatting.isBlank(firstTranId)
                ? firstTranId.trim()
                : getStringScreenData(state, COMMAREA_FIRST_TRAN_ID);

        if (effectivePage <= 1) {
            return ScreenResponse.builder(SCREEN_LIST)
                    .message(MSG_ALREADY_TOP)
                    .messageSeverity(MessageSeverity.INFO)
                    .commarea(state)
                    .build();
        }

        if (TransactionFormatting.isBlank(anchor)) {
            return listTransactions("", state);
        }

        // Fetch PAGE_SIZE + 2 starting <= anchor descending so we can skip anchor and detect if more precede
        List<TransactionEntity> rawDesc = transactionRepository
                .findByTranIdLessThanEqualOrderByTranIdDesc(anchor, PageRequest.of(0, PAGE_SIZE + 2))
                .getContent();

        List<TransactionEntity> beforeAnchorDesc = new ArrayList<>();
        for (TransactionEntity entity : rawDesc) {
            if (entity.getTranId().compareTo(anchor) < 0) {
                beforeAnchorDesc.add(entity);
            }
        }

        if (beforeAnchorDesc.isEmpty()) {
            updatePagingCommarea(state, anchor, getStringScreenData(state, COMMAREA_LAST_TRAN_ID), 1, true);
            return ScreenResponse.builder(SCREEN_LIST)
                    .message(MSG_REACHED_TOP)
                    .messageSeverity(MessageSeverity.INFO)
                    .commarea(state)
                    .build();
        }

        boolean hasMoreBefore = beforeAnchorDesc.size() > PAGE_SIZE;
        List<TransactionEntity> pageEntities = new ArrayList<>(
                hasMoreBefore ? beforeAnchorDesc.subList(0, PAGE_SIZE) : beforeAnchorDesc);
        Collections.reverse(pageEntities);

        List<TransactionListRow> rows = toRows(pageEntities);
        int prevPageNum = hasMoreBefore ? Math.max(1, effectivePage - 1) : 1;
        String firstKey = rows.getFirst().tranId();
        String lastKey = rows.getLast().tranId();
        updatePagingCommarea(state, firstKey, lastKey, prevPageNum, true);

        PagingResult<TransactionListRow> page = new PagingResult<>(
                rows, prevPageNum, PAGE_SIZE, (long) prevPageNum * PAGE_SIZE + 1L,
                prevPageNum > 1, true, firstKey, lastKey);

        String message = prevPageNum == 1 && !hasMoreBefore ? MSG_REACHED_TOP : "";
        return ScreenResponse.builder(SCREEN_LIST)
                .message(message)
                .messageSeverity(MessageSeverity.INFO)
                .field("searchTranId", "")
                .field("page", page)
                .commarea(state)
                .build();
    }

    /**
     * Handles row selection ({@code SEL0001}..{@code SEL0010} in {@code PROCESS-ENTER-KEY}).
     * Accepts {@code S} or {@code s} and transitions COMMAREA to {@code COTRN01C}.
     */
    public ScreenResponse selectTransaction(String selectionFlag, String selectedTranId, CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        String flag = TransactionFormatting.trimToEmpty(selectionFlag);
        String tranId = TransactionFormatting.trimToEmpty(selectedTranId);

        if (flag.isEmpty() || tranId.isEmpty()) {
            return listTransactions("", state);
        }

        if ("S".equalsIgnoreCase(flag)) {
            state.setFromTranId(CardDemoConstants.TRAN_TRAN_LIST);
            state.setFromProgram(SCREEN_LIST);
            state.setToTranId(CardDemoConstants.TRAN_TRAN_VIEW);
            state.setToProgram(SCREEN_VIEW);
            state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);
            state.putScreenData(COMMAREA_SELECTED_TRAN_ID, tranId);

            return ScreenResponse.builder(SCREEN_VIEW)
                    .message("")
                    .messageSeverity(MessageSeverity.INFO)
                    .field("selectedTranId", tranId)
                    .commarea(state)
                    .build();
        }

        return ScreenResponse.builder(SCREEN_LIST)
                .message(MSG_INVALID_SELECTION)
                .messageSeverity(MessageSeverity.ERROR)
                .fieldError("selection", MSG_INVALID_SELECTION, "INVALID_SELECTION")
                .commarea(state)
                .build();
    }

    /**
     * PF3 — Return to Main Menu ({@code COMEN01C}).
     */
    public ScreenResponse returnToMenu(CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        state.setFromTranId(CardDemoConstants.TRAN_TRAN_LIST);
        state.setFromProgram(SCREEN_LIST);
        state.setToTranId(CardDemoConstants.TRAN_MAIN_MENU);
        state.setToProgram(SCREEN_MAIN_MENU);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);
        return ScreenResponse.ok(SCREEN_MAIN_MENU, state);
    }

    private static List<TransactionListRow> toRows(List<TransactionEntity> entities) {
        List<TransactionListRow> rows = new ArrayList<>(entities.size());
        for (TransactionEntity e : entities) {
            rows.add(new TransactionListRow(
                    e.getTranId(),
                    TransactionFormatting.formatOrigDateMmDdYy(e.getTranOrigTs()),
                    e.getTranDesc(),
                    TransactionFormatting.truncateDescription(e.getTranDesc()),
                    e.getTranAmt(),
                    TransactionFormatting.formatCobolAmount(e.getTranAmt())
            ));
        }
        return rows;
    }

    private static void updatePagingCommarea(
            CardDemoCommarea state, String firstKey, String lastKey, int pageNum, boolean hasNext) {
        state.putScreenData(COMMAREA_FIRST_TRAN_ID, firstKey);
        state.putScreenData(COMMAREA_LAST_TRAN_ID, lastKey);
        state.putScreenData(COMMAREA_PAGE_NUM, pageNum);
        state.putScreenData(COMMAREA_NEXT_PAGE, hasNext);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);
    }

    private static CardDemoCommarea ensureCommarea(CardDemoCommarea commarea) {
        return commarea != null ? commarea : new CardDemoCommarea();
    }

    private static int getIntScreenData(CardDemoCommarea state, String key, int defaultValue) {
        Object val = state.getScreenDataValue(key);
        return val instanceof Number n ? n.intValue() : defaultValue;
    }

    private static boolean getBooleanScreenData(CardDemoCommarea state, String key, boolean defaultValue) {
        Object val = state.getScreenDataValue(key);
        return val instanceof Boolean b ? b : defaultValue;
    }

    private static String getStringScreenData(CardDemoCommarea state, String key) {
        Object val = state.getScreenDataValue(key);
        return val instanceof String s ? s : "";
    }
}
