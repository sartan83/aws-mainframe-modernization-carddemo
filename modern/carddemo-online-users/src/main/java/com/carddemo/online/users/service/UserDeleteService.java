package com.carddemo.online.users.service;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.users.UserAdminMessages;
import com.carddemo.online.users.dto.UserSummaryDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Migration of CICS COBOL program {@code COUSR03C.cbl} (Transaction {@code CU03}):
 * Fetch user for confirmation and delete from {@code USRSEC}.
 */
@Service
public class UserDeleteService {

    private static final UserSummaryDto EMPTY_USER = new UserSummaryDto("", "", "", "");

    private final UserSecurityRepository userSecurityRepository;
    private final UserAdminSupport support;

    public UserDeleteService(UserSecurityRepository userSecurityRepository, UserAdminSupport support) {
        this.userSecurityRepository = userSecurityRepository;
        this.support = support;
    }

    @Transactional(readOnly = true)
    public ScreenResponse enter(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_DELETE);
        commarea.setToProgram(UserAdminMessages.PGM_USER_DELETE);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        Object selected = commarea.getScreenData().remove(UserAdminMessages.KEY_USR_SELECTED);
        if (selected != null && !selected.toString().isBlank()) {
            return fetchUser(commarea, selected.toString());
        }
        return buildDeleteResponse(commarea, EMPTY_USER, false, "", MessageSeverity.INFO, null, null);
    }

    @Transactional(readOnly = true)
    public ScreenResponse fetchUser(CardDemoCommarea commarea, String rawUserId) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_DELETE);
        commarea.setToProgram(UserAdminMessages.PGM_USER_DELETE);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        String userId = support.trimToEmpty(rawUserId);
        if (userId.isEmpty()) {
            return buildDeleteResponse(commarea, EMPTY_USER, false, UserAdminMessages.MSG_USER_ID_EMPTY,
                    MessageSeverity.ERROR, "userId", "REQUIRED");
        }

        Optional<UserSecurityEntity> found = userSecurityRepository.findById(userId);
        if (found.isEmpty()) {
            return buildDeleteResponse(commarea, new UserSummaryDto(userId, "", "", ""), false,
                    UserAdminMessages.MSG_USER_NOT_FOUND, MessageSeverity.ERROR, "userId", "NOT_FOUND");
        }

        return buildDeleteResponse(commarea, UserSummaryDto.fromEntity(found.get()), true,
                UserAdminMessages.MSG_PRESS_PF5_TO_DELETE, MessageSeverity.INFO, null, null);
    }

    @Transactional
    public ScreenResponse deleteUser(CardDemoCommarea commarea, String rawUserId) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_DELETE);
        commarea.setToProgram(UserAdminMessages.PGM_USER_DELETE);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        String userId = support.trimToEmpty(rawUserId);
        if (userId.isEmpty()) {
            return buildDeleteResponse(commarea, EMPTY_USER, false, UserAdminMessages.MSG_USER_ID_EMPTY,
                    MessageSeverity.ERROR, "userId", "REQUIRED");
        }

        Optional<UserSecurityEntity> existingOpt = userSecurityRepository.findById(userId);
        if (existingOpt.isEmpty()) {
            return buildDeleteResponse(commarea, new UserSummaryDto(userId, "", "", ""), false,
                    UserAdminMessages.MSG_USER_NOT_FOUND, MessageSeverity.ERROR, "userId", "NOT_FOUND");
        }

        userSecurityRepository.delete(existingOpt.get());
        return buildDeleteResponse(commarea, EMPTY_USER, false, UserAdminMessages.userDeleted(userId),
                MessageSeverity.SUCCESS, null, null);
    }

    public ScreenResponse clear(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        return buildDeleteResponse(commarea, EMPTY_USER, false, "", MessageSeverity.INFO, null, null);
    }

    public ScreenResponse back(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        String returnProgram = support.resolveReturnProgram(commarea, UserAdminMessages.PGM_USER_DELETE);
        String returnTranId = support.resolveReturnTranId(returnProgram);
        commarea.setToTranId(CardDemoConstants.TRAN_USER_DELETE);
        commarea.setToProgram(UserAdminMessages.PGM_USER_DELETE);
        commarea.transitionTo(returnTranId, returnProgram);
        return ScreenResponse.ok(returnProgram, commarea);
    }

    public ScreenResponse exit(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_DELETE);
        commarea.setToProgram(UserAdminMessages.PGM_USER_DELETE);
        commarea.transitionTo(CardDemoConstants.TRAN_ADMIN_MENU, CardDemoConstants.PGM_ADMIN_MENU);
        return ScreenResponse.ok(CardDemoConstants.PGM_ADMIN_MENU, commarea);
    }

    public ScreenResponse invalidKey(CardDemoCommarea commarea, UserSummaryDto currentUser) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        UserSummaryDto user = currentUser == null ? EMPTY_USER : currentUser;
        return buildDeleteResponse(commarea, user, !user.userId().isEmpty(), CardDemoMessages.MSG_INVALID_KEY,
                MessageSeverity.ERROR, null, null);
    }

    private ScreenResponse buildDeleteResponse(
            CardDemoCommarea commarea,
            UserSummaryDto user,
            boolean confirmPending,
            String message,
            MessageSeverity severity,
            String errorField,
            String errorCode) {
        ScreenResponse.Builder builder = ScreenResponse.builder(UserAdminMessages.PGM_USER_DELETE)
                .message(message)
                .messageSeverity(severity)
                .commarea(commarea)
                .field("header", support.buildHeader(CardDemoConstants.TRAN_USER_DELETE, UserAdminMessages.PGM_USER_DELETE))
                .field("user", user)
                .field("confirmPending", confirmPending);
        if (errorField != null) {
            builder.fieldError(errorField, message, errorCode);
        }
        return builder.build();
    }
}
