package com.carddemo.online.users.service;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.users.UserAdminMessages;
import com.carddemo.online.users.dto.UserDetailDto;
import com.carddemo.online.users.dto.UserUpdateRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Migration of CICS COBOL program {@code COUSR02C.cbl} (Transaction {@code CU02}):
 * Fetch and update an existing user in {@code USRSEC} with change detection.
 */
@Service
public class UserUpdateService {

    private final UserSecurityRepository userSecurityRepository;
    private final UserAdminSupport support;

    public UserUpdateService(UserSecurityRepository userSecurityRepository, UserAdminSupport support) {
        this.userSecurityRepository = userSecurityRepository;
        this.support = support;
    }

    @Transactional(readOnly = true)
    public ScreenResponse enter(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_UPDATE);
        commarea.setToProgram(UserAdminMessages.PGM_USER_UPDATE);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        Object selected = commarea.getScreenData().remove(UserAdminMessages.KEY_USR_SELECTED);
        if (selected != null && !selected.toString().isBlank()) {
            return fetchUser(commarea, selected.toString());
        }
        return buildUpdateResponse(commarea, UserDetailDto.empty(), "", MessageSeverity.INFO, null, null);
    }

    @Transactional(readOnly = true)
    public ScreenResponse fetchUser(CardDemoCommarea commarea, String rawUserId) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_UPDATE);
        commarea.setToProgram(UserAdminMessages.PGM_USER_UPDATE);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        String userId = support.trimToEmpty(rawUserId);
        if (userId.isEmpty()) {
            return buildUpdateResponse(commarea, UserDetailDto.empty(), UserAdminMessages.MSG_USER_ID_EMPTY,
                    MessageSeverity.ERROR, "userId", "REQUIRED");
        }

        Optional<UserSecurityEntity> found = userSecurityRepository.findById(userId);
        if (found.isEmpty()) {
            return buildUpdateResponse(commarea, new UserDetailDto(userId, "", "", "", ""),
                    UserAdminMessages.MSG_USER_NOT_FOUND, MessageSeverity.ERROR, "userId", "NOT_FOUND");
        }

        return buildUpdateResponse(commarea, UserDetailDto.fromEntity(found.get()),
                UserAdminMessages.MSG_PRESS_PF5_TO_SAVE, MessageSeverity.INFO, null, null);
    }

    @Transactional
    public ScreenResponse updateUser(CardDemoCommarea commarea, UserUpdateRequest request) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_UPDATE);
        commarea.setToProgram(UserAdminMessages.PGM_USER_UPDATE);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        String userId = request == null ? "" : support.trimToEmpty(request.userId());
        String firstName = request == null ? "" : support.trimToEmpty(request.firstName());
        String lastName = request == null ? "" : support.trimToEmpty(request.lastName());
        String password = request == null ? "" : support.trimToEmpty(request.password());
        String userType = request == null ? "" : support.normalizeUserType(request.userType());

        UserDetailDto submitted = new UserDetailDto(userId, firstName, lastName, password, userType);

        // Exact COBOL EVALUATE validation order in COUSR02C.cbl
        if (userId.isEmpty()) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_USER_ID_EMPTY,
                    MessageSeverity.ERROR, "userId", "REQUIRED");
        }
        if (firstName.isEmpty()) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_FIRST_NAME_EMPTY,
                    MessageSeverity.ERROR, "firstName", "REQUIRED");
        }
        if (lastName.isEmpty()) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_LAST_NAME_EMPTY,
                    MessageSeverity.ERROR, "lastName", "REQUIRED");
        }
        if (password.isEmpty()) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_PASSWORD_EMPTY,
                    MessageSeverity.ERROR, "password", "REQUIRED");
        }
        if (userType.isEmpty()) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_USER_TYPE_EMPTY,
                    MessageSeverity.ERROR, "userType", "REQUIRED");
        }

        if (firstName.length() > 20) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_FIRST_NAME_TOO_LONG,
                    MessageSeverity.ERROR, "firstName", "MAX_LENGTH");
        }
        if (lastName.length() > 20) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_LAST_NAME_TOO_LONG,
                    MessageSeverity.ERROR, "lastName", "MAX_LENGTH");
        }
        if (password.length() > 8) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_PASSWORD_TOO_LONG,
                    MessageSeverity.ERROR, "password", "MAX_LENGTH");
        }
        if (!support.isValidUserType(userType)) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_USER_TYPE_INVALID,
                    MessageSeverity.ERROR, "userType", "INVALID_VALUE");
        }

        Optional<UserSecurityEntity> existingOpt = userSecurityRepository.findById(userId);
        if (existingOpt.isEmpty()) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_USER_NOT_FOUND,
                    MessageSeverity.ERROR, "userId", "NOT_FOUND");
        }

        UserSecurityEntity existing = existingOpt.get();
        boolean modified = false;
        if (!firstName.equals(existing.getFirstName())) {
            existing.setFirstName(firstName);
            modified = true;
        }
        if (!lastName.equals(existing.getLastName())) {
            existing.setLastName(lastName);
            modified = true;
        }
        if (!password.equals(existing.getPassword())) {
            existing.setPassword(password);
            modified = true;
        }
        if (!userType.equals(existing.getUserType())) {
            existing.setUserType(userType);
            modified = true;
        }

        if (!modified) {
            return buildUpdateResponse(commarea, submitted, UserAdminMessages.MSG_PLEASE_MODIFY,
                    MessageSeverity.ERROR, null, null);
        }

        userSecurityRepository.save(existing);
        return buildUpdateResponse(commarea, UserDetailDto.fromEntity(existing),
                UserAdminMessages.userUpdated(userId), MessageSeverity.SUCCESS, null, null);
    }

    @Transactional
    public ScreenResponse saveAndExit(CardDemoCommarea commarea, UserUpdateRequest request) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        if (request != null && !support.trimToEmpty(request.userId()).isEmpty()) {
            updateUser(commarea, request);
        }
        String returnProgram = support.resolveReturnProgram(commarea, UserAdminMessages.PGM_USER_UPDATE);
        String returnTranId = support.resolveReturnTranId(returnProgram);
        commarea.setToTranId(CardDemoConstants.TRAN_USER_UPDATE);
        commarea.setToProgram(UserAdminMessages.PGM_USER_UPDATE);
        commarea.transitionTo(returnTranId, returnProgram);
        return ScreenResponse.ok(returnProgram, commarea);
    }

    public ScreenResponse clear(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        return buildUpdateResponse(commarea, UserDetailDto.empty(), "", MessageSeverity.INFO, null, null);
    }

    public ScreenResponse cancel(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_UPDATE);
        commarea.setToProgram(UserAdminMessages.PGM_USER_UPDATE);
        commarea.transitionTo(CardDemoConstants.TRAN_ADMIN_MENU, CardDemoConstants.PGM_ADMIN_MENU);
        return ScreenResponse.ok(CardDemoConstants.PGM_ADMIN_MENU, commarea);
    }

    public ScreenResponse invalidKey(CardDemoCommarea commarea, UserDetailDto currentForm) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        UserDetailDto form = currentForm == null ? UserDetailDto.empty() : currentForm;
        return buildUpdateResponse(commarea, form, CardDemoMessages.MSG_INVALID_KEY, MessageSeverity.ERROR, null, null);
    }

    private ScreenResponse buildUpdateResponse(
            CardDemoCommarea commarea,
            UserDetailDto user,
            String message,
            MessageSeverity severity,
            String errorField,
            String errorCode) {
        ScreenResponse.Builder builder = ScreenResponse.builder(UserAdminMessages.PGM_USER_UPDATE)
                .message(message)
                .messageSeverity(severity)
                .commarea(commarea)
                .field("header", support.buildHeader(CardDemoConstants.TRAN_USER_UPDATE, UserAdminMessages.PGM_USER_UPDATE))
                .field("user", user);
        if (errorField != null) {
            builder.fieldError(errorField, message, errorCode);
        }
        return builder.build();
    }
}
