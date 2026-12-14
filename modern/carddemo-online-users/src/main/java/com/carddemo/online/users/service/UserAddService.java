package com.carddemo.online.users.service;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.users.UserAdminMessages;
import com.carddemo.online.users.dto.UserAddRequest;
import com.carddemo.online.users.dto.UserDetailDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Migration of CICS COBOL program {@code COUSR01C.cbl} (Transaction {@code CU01}):
 * Add a new Regular or Admin user to {@code USRSEC}.
 */
@Service
public class UserAddService {

    private final UserSecurityRepository userSecurityRepository;
    private final UserAdminSupport support;

    public UserAddService(UserSecurityRepository userSecurityRepository, UserAdminSupport support) {
        this.userSecurityRepository = userSecurityRepository;
        this.support = support;
    }

    public ScreenResponse enter(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_ADD);
        commarea.setToProgram(UserAdminMessages.PGM_USER_ADD);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);
        return buildAddResponse(commarea, UserDetailDto.empty(), "", MessageSeverity.INFO, null, null);
    }

    @Transactional
    public ScreenResponse addUser(CardDemoCommarea commarea, UserAddRequest request) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_ADD);
        commarea.setToProgram(UserAdminMessages.PGM_USER_ADD);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        String firstName = request == null ? "" : support.trimToEmpty(request.firstName());
        String lastName = request == null ? "" : support.trimToEmpty(request.lastName());
        String userId = request == null ? "" : support.trimToEmpty(request.userId());
        String password = request == null ? "" : support.trimToEmpty(request.password());
        String userType = request == null ? "" : support.normalizeUserType(request.userType());

        UserDetailDto submitted = new UserDetailDto(userId, firstName, lastName, password, userType);

        // Exact COBOL EVALUATE validation order in COUSR01C.cbl
        if (firstName.isEmpty()) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_FIRST_NAME_EMPTY,
                    MessageSeverity.ERROR, "firstName", "REQUIRED");
        }
        if (lastName.isEmpty()) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_LAST_NAME_EMPTY,
                    MessageSeverity.ERROR, "lastName", "REQUIRED");
        }
        if (userId.isEmpty()) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_USER_ID_EMPTY,
                    MessageSeverity.ERROR, "userId", "REQUIRED");
        }
        if (password.isEmpty()) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_PASSWORD_EMPTY,
                    MessageSeverity.ERROR, "password", "REQUIRED");
        }
        if (userType.isEmpty()) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_USER_TYPE_EMPTY,
                    MessageSeverity.ERROR, "userType", "REQUIRED");
        }

        if (firstName.length() > 20) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_FIRST_NAME_TOO_LONG,
                    MessageSeverity.ERROR, "firstName", "MAX_LENGTH");
        }
        if (lastName.length() > 20) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_LAST_NAME_TOO_LONG,
                    MessageSeverity.ERROR, "lastName", "MAX_LENGTH");
        }
        if (userId.length() > 8) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_USER_ID_TOO_LONG,
                    MessageSeverity.ERROR, "userId", "MAX_LENGTH");
        }
        if (password.length() > 8) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_PASSWORD_TOO_LONG,
                    MessageSeverity.ERROR, "password", "MAX_LENGTH");
        }
        if (!support.isValidUserType(userType)) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_USER_TYPE_INVALID,
                    MessageSeverity.ERROR, "userType", "INVALID_VALUE");
        }

        if (userSecurityRepository.existsById(userId)) {
            return buildAddResponse(commarea, submitted, UserAdminMessages.MSG_USER_ALREADY_EXISTS,
                    MessageSeverity.ERROR, "userId", "DUPLICATE");
        }

        userSecurityRepository.save(new UserSecurityEntity(userId, firstName, lastName, password, userType));
        return buildAddResponse(commarea, UserDetailDto.empty(), UserAdminMessages.userAdded(userId),
                MessageSeverity.SUCCESS, null, null);
    }

    public ScreenResponse clear(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        return buildAddResponse(commarea, UserDetailDto.empty(), "", MessageSeverity.INFO, null, null);
    }

    public ScreenResponse back(CardDemoCommarea commarea) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        commarea.setToTranId(CardDemoConstants.TRAN_USER_ADD);
        commarea.setToProgram(UserAdminMessages.PGM_USER_ADD);
        commarea.transitionTo(CardDemoConstants.TRAN_ADMIN_MENU, CardDemoConstants.PGM_ADMIN_MENU);
        return ScreenResponse.ok(CardDemoConstants.PGM_ADMIN_MENU, commarea);
    }

    public ScreenResponse invalidKey(CardDemoCommarea commarea, UserDetailDto currentForm) {
        Optional<ScreenResponse> denied = support.checkAdminAccess(commarea);
        if (denied.isPresent()) {
            return denied.get();
        }
        UserDetailDto form = currentForm == null ? UserDetailDto.empty() : currentForm;
        return buildAddResponse(commarea, form, CardDemoMessages.MSG_INVALID_KEY, MessageSeverity.ERROR, null, null);
    }

    private ScreenResponse buildAddResponse(
            CardDemoCommarea commarea,
            UserDetailDto user,
            String message,
            MessageSeverity severity,
            String errorField,
            String errorCode) {
        ScreenResponse.Builder builder = ScreenResponse.builder(UserAdminMessages.PGM_USER_ADD)
                .message(message)
                .messageSeverity(severity)
                .commarea(commarea)
                .field("header", support.buildHeader(CardDemoConstants.TRAN_USER_ADD, UserAdminMessages.PGM_USER_ADD))
                .field("user", user);
        if (errorField != null) {
            builder.fieldError(errorField, message, errorCode);
        }
        return builder.build();
    }
}
