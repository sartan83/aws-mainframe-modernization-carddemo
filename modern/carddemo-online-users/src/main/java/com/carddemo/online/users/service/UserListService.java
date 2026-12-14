package com.carddemo.online.users.service;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.PagingResult;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.users.UserAdminMessages;
import com.carddemo.online.users.dto.UserSummaryDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Migration of CICS COBOL program {@code COUSR00C.cbl} (Transaction {@code CU00}):
 * List users from {@code USRSEC} with 10-row PF7/PF8 paging, User ID search,
 * and {@code U}/{@code D} line selection.
 */
@Service
@Transactional(readOnly = true)
public class UserListService {

    private final UserSecurityRepository userSecurityRepository;
    private final UserAdminSupport support;

    public UserListService(UserSecurityRepository userSecurityRepository, UserAdminSupport support) {
        this.userSecurityRepository = userSecurityRepository;
        this.support = support;
    }

    public ScreenResponse enter(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_LIST);
        commarea.setToProgram(UserAdminMessages.PGM_USER_LIST);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);
        commarea.putScreenData(UserAdminMessages.KEY_USR_SEL_FLG, "");
        commarea.putScreenData(UserAdminMessages.KEY_USR_SELECTED, "");
        return loadFirstPage(commarea, "", "");
    }

    public ScreenResponse search(CardDemoCommarea commarea, String searchUserId) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_LIST);
        commarea.setToProgram(UserAdminMessages.PGM_USER_LIST);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);
        return loadFirstPage(commarea, support.trimToEmpty(searchUserId), "");
    }

    public ScreenResponse selectLine(CardDemoCommarea commarea, String selectionCode, String selectedUserId) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        String code = support.trimToEmpty(selectionCode);
        String targetUserId = support.trimToEmpty(selectedUserId);

        if (code.isEmpty() || targetUserId.isEmpty()) {
            return loadFirstPage(commarea, "", "");
        }

        if ("U".equalsIgnoreCase(code)) {
            commarea.putScreenData(UserAdminMessages.KEY_USR_SEL_FLG, "U");
            commarea.putScreenData(UserAdminMessages.KEY_USR_SELECTED, targetUserId);
            commarea.setToTranId(CardDemoConstants.TRAN_USER_LIST);
            commarea.setToProgram(UserAdminMessages.PGM_USER_LIST);
            commarea.transitionTo(CardDemoConstants.TRAN_USER_UPDATE, UserAdminMessages.PGM_USER_UPDATE);
            return ScreenResponse.builder(UserAdminMessages.PGM_USER_UPDATE)
                    .commarea(commarea)
                    .field("selectedUserId", targetUserId)
                    .build();
        }

        if ("D".equalsIgnoreCase(code)) {
            commarea.putScreenData(UserAdminMessages.KEY_USR_SEL_FLG, "D");
            commarea.putScreenData(UserAdminMessages.KEY_USR_SELECTED, targetUserId);
            commarea.setToTranId(CardDemoConstants.TRAN_USER_LIST);
            commarea.setToProgram(UserAdminMessages.PGM_USER_LIST);
            commarea.transitionTo(CardDemoConstants.TRAN_USER_DELETE, UserAdminMessages.PGM_USER_DELETE);
            return ScreenResponse.builder(UserAdminMessages.PGM_USER_DELETE)
                    .commarea(commarea)
                    .field("selectedUserId", targetUserId)
                    .build();
        }

        return reloadCurrentPage(commarea, UserAdminMessages.MSG_INVALID_SELECTION, MessageSeverity.ERROR);
    }

    public ScreenResponse pageForward(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }

        boolean nextPage = getNextPageFlag(commarea);
        if (!nextPage) {
            return reloadCurrentPage(commarea, UserAdminMessages.MSG_ALREADY_AT_BOTTOM, MessageSeverity.INFO);
        }

        String lastKey = getScreenString(commarea, UserAdminMessages.KEY_USRID_LAST);
        int currentPageNum = Math.max(1, getPageNum(commarea));

        Page<UserSecurityEntity> fetched = userSecurityRepository
                .findByUserIdGreaterThanEqualOrderByUserIdAsc(lastKey, PageRequest.of(0, UserAdminMessages.PAGE_SIZE + 2));

        List<UserSecurityEntity> remaining = new ArrayList<>(fetched.getContent());
        if (!remaining.isEmpty() && !lastKey.isEmpty() && remaining.getFirst().getUserId().equals(lastKey)) {
            remaining.removeFirst();
        }

        if (remaining.isEmpty()) {
            commarea.putScreenData(UserAdminMessages.KEY_NEXT_PAGE, false);
            return reloadCurrentPage(commarea, UserAdminMessages.MSG_REACHED_BOTTOM, MessageSeverity.INFO);
        }

        boolean hasNext = remaining.size() > UserAdminMessages.PAGE_SIZE;
        List<UserSecurityEntity> pageEntities = remaining.subList(0, Math.min(UserAdminMessages.PAGE_SIZE, remaining.size()));
        List<UserSummaryDto> items = pageEntities.stream().map(UserSummaryDto::fromEntity).toList();

        int newPageNum = currentPageNum + 1;
        String newFirstKey = items.getFirst().userId();
        String newLastKey = items.getLast().userId();
        long totalItems = userSecurityRepository.count();

        storePagingState(commarea, newFirstKey, newLastKey, newPageNum, hasNext);

        String message = hasNext ? "" : UserAdminMessages.MSG_REACHED_BOTTOM;
        PagingResult<UserSummaryDto> paging = new PagingResult<>(
                items, newPageNum, UserAdminMessages.PAGE_SIZE, totalItems, newPageNum > 1, hasNext, newFirstKey, newLastKey);

        return buildListResponse(commarea, paging, "", message, MessageSeverity.INFO);
    }

    public ScreenResponse pageBackward(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }

        int currentPageNum = getPageNum(commarea);
        if (currentPageNum <= 1) {
            return reloadCurrentPage(commarea, UserAdminMessages.MSG_ALREADY_AT_TOP, MessageSeverity.INFO);
        }

        String firstKey = getScreenString(commarea, UserAdminMessages.KEY_USRID_FIRST);
        Page<UserSecurityEntity> fetched = userSecurityRepository
                .findByUserIdLessThanEqualOrderByUserIdDesc(firstKey, PageRequest.of(0, UserAdminMessages.PAGE_SIZE + 2));

        List<UserSecurityEntity> remaining = new ArrayList<>(fetched.getContent());
        if (!remaining.isEmpty() && !firstKey.isEmpty() && remaining.getFirst().getUserId().equals(firstKey)) {
            remaining.removeFirst();
        }

        if (remaining.isEmpty()) {
            commarea.putScreenData(UserAdminMessages.KEY_PAGE_NUM, 1);
            return reloadCurrentPage(commarea, UserAdminMessages.MSG_REACHED_TOP, MessageSeverity.INFO);
        }

        boolean hasMoreBefore = remaining.size() > UserAdminMessages.PAGE_SIZE;
        List<UserSecurityEntity> pageEntities = new ArrayList<>(
                remaining.subList(0, Math.min(UserAdminMessages.PAGE_SIZE, remaining.size())));
        Collections.reverse(pageEntities);
        List<UserSummaryDto> items = pageEntities.stream().map(UserSummaryDto::fromEntity).toList();

        int newPageNum = hasMoreBefore ? Math.max(1, currentPageNum - 1) : 1;
        String newFirstKey = items.getFirst().userId();
        String newLastKey = items.getLast().userId();
        long totalItems = userSecurityRepository.count();

        storePagingState(commarea, newFirstKey, newLastKey, newPageNum, true);

        String message = hasMoreBefore ? "" : UserAdminMessages.MSG_REACHED_TOP;
        PagingResult<UserSummaryDto> paging = new PagingResult<>(
                items, newPageNum, UserAdminMessages.PAGE_SIZE, totalItems, newPageNum > 1, true, newFirstKey, newLastKey);

        return buildListResponse(commarea, paging, "", message, MessageSeverity.INFO);
    }

    public ScreenResponse back(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_LIST);
        commarea.setToProgram(UserAdminMessages.PGM_USER_LIST);
        commarea.transitionTo(CardDemoConstants.TRAN_ADMIN_MENU, CardDemoConstants.PGM_ADMIN_MENU);
        return ScreenResponse.ok(CardDemoConstants.PGM_ADMIN_MENU, commarea);
    }

    public ScreenResponse invalidKey(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        return reloadCurrentPage(commarea, CardDemoMessages.MSG_INVALID_KEY, MessageSeverity.ERROR);
    }

    private ScreenResponse loadFirstPage(CardDemoCommarea commarea, String startKey, String overrideMessage) {
        Page<UserSecurityEntity> fetched = userSecurityRepository
                .findByUserIdGreaterThanEqualOrderByUserIdAsc(startKey, PageRequest.of(0, UserAdminMessages.PAGE_SIZE + 1));

        List<UserSecurityEntity> content = fetched.getContent();
        long totalItems = userSecurityRepository.count();

        if (content.isEmpty()) {
            storePagingState(commarea, "", "", 1, false);
            PagingResult<UserSummaryDto> emptyPaging = new PagingResult<>(
                    List.of(), 1, UserAdminMessages.PAGE_SIZE, totalItems, false, false, null, null);
            String msg = overrideMessage.isEmpty() ? UserAdminMessages.MSG_AT_TOP : overrideMessage;
            return buildListResponse(commarea, emptyPaging, startKey, msg, MessageSeverity.INFO);
        }

        boolean hasNext = content.size() > UserAdminMessages.PAGE_SIZE;
        List<UserSecurityEntity> pageEntities = content.subList(0, Math.min(UserAdminMessages.PAGE_SIZE, content.size()));
        List<UserSummaryDto> items = pageEntities.stream().map(UserSummaryDto::fromEntity).toList();

        String firstKey = items.getFirst().userId();
        String lastKey = items.getLast().userId();
        storePagingState(commarea, firstKey, lastKey, 1, hasNext);

        String message = !overrideMessage.isEmpty()
                ? overrideMessage
                : (hasNext ? "" : UserAdminMessages.MSG_REACHED_BOTTOM);
        PagingResult<UserSummaryDto> paging = new PagingResult<>(
                items, 1, UserAdminMessages.PAGE_SIZE, totalItems, false, hasNext, firstKey, lastKey);

        return buildListResponse(commarea, paging, "", message, MessageSeverity.INFO);
    }

    private ScreenResponse reloadCurrentPage(CardDemoCommarea commarea, String message, MessageSeverity severity) {
        String firstKey = getScreenString(commarea, UserAdminMessages.KEY_USRID_FIRST);
        int pageNum = Math.max(1, getPageNum(commarea));
        Page<UserSecurityEntity> fetched = userSecurityRepository
                .findByUserIdGreaterThanEqualOrderByUserIdAsc(firstKey, PageRequest.of(0, UserAdminMessages.PAGE_SIZE + 1));

        List<UserSecurityEntity> content = fetched.getContent();
        long totalItems = userSecurityRepository.count();

        if (content.isEmpty()) {
            PagingResult<UserSummaryDto> emptyPaging = new PagingResult<>(
                    List.of(), pageNum, UserAdminMessages.PAGE_SIZE, totalItems, pageNum > 1, false, null, null);
            return buildListResponse(commarea, emptyPaging, "", message, severity);
        }

        boolean hasNext = content.size() > UserAdminMessages.PAGE_SIZE;
        List<UserSecurityEntity> pageEntities = content.subList(0, Math.min(UserAdminMessages.PAGE_SIZE, content.size()));
        List<UserSummaryDto> items = pageEntities.stream().map(UserSummaryDto::fromEntity).toList();

        String newFirstKey = items.getFirst().userId();
        String newLastKey = items.getLast().userId();
        storePagingState(commarea, newFirstKey, newLastKey, pageNum, hasNext);

        PagingResult<UserSummaryDto> paging = new PagingResult<>(
                items, pageNum, UserAdminMessages.PAGE_SIZE, totalItems, pageNum > 1, hasNext, newFirstKey, newLastKey);

        return buildListResponse(commarea, paging, "", message, severity);
    }

    private ScreenResponse buildListResponse(
            CardDemoCommarea commarea,
            PagingResult<UserSummaryDto> paging,
            String searchUserId,
            String message,
            MessageSeverity severity) {
        return ScreenResponse.builder(UserAdminMessages.PGM_USER_LIST)
                .message(message)
                .messageSeverity(severity)
                .commarea(commarea)
                .field("header", support.buildHeader(CardDemoConstants.TRAN_USER_LIST, UserAdminMessages.PGM_USER_LIST))
                .field("paging", paging)
                .field("users", paging.items())
                .field("pageNumber", paging.pageNumber())
                .field("searchUserId", searchUserId)
                .build();
    }

    private void storePagingState(CardDemoCommarea commarea, String firstKey, String lastKey, int pageNum, boolean nextPage) {
        commarea.putScreenData(UserAdminMessages.KEY_USRID_FIRST, firstKey);
        commarea.putScreenData(UserAdminMessages.KEY_USRID_LAST, lastKey);
        commarea.putScreenData(UserAdminMessages.KEY_PAGE_NUM, pageNum);
        commarea.putScreenData(UserAdminMessages.KEY_NEXT_PAGE, nextPage);
    }

    private String getScreenString(CardDemoCommarea commarea, String key) {
        Object val = commarea.getScreenDataValue(key);
        return val == null ? "" : val.toString();
    }

    private int getPageNum(CardDemoCommarea commarea) {
        Object val = commarea.getScreenDataValue(UserAdminMessages.KEY_PAGE_NUM);
        if (val instanceof Number number) {
            return number.intValue();
        }
        return 1;
    }

    private boolean getNextPageFlag(CardDemoCommarea commarea) {
        Object val = commarea.getScreenDataValue(UserAdminMessages.KEY_NEXT_PAGE);
        if (val instanceof Boolean flag) {
            return flag;
        }
        return false;
    }
}
