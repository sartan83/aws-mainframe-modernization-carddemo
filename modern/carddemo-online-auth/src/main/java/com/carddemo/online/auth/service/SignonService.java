package com.carddemo.online.auth.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.auth.dto.ScreenHeader;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;

/**
 * Port of {@code COSGN00C.cbl} (CICS Transaction {@code CC00}, BMS Mapset {@code COSGN00}).
 * Handles user authentication against {@code usrsec}, COMMAREA initialization,
 * admin ({@code A}) vs regular user ({@code U}) routing, and PF3 signoff.
 */
@Service
public class SignonService {

    public static final String MSG_ENTER_USER_ID = "Please enter User ID ...";
    public static final String MSG_ENTER_PASSWORD = "Please enter Password ...";
    public static final String MSG_WRONG_PASSWORD = "Wrong Password. Try again ...";
    public static final String MSG_USER_NOT_FOUND = "User not found. Try again ...";
    public static final String MSG_UNABLE_TO_VERIFY = "Unable to verify the User ...";

    public static final String MAP_NAME = "COSGN0A";
    public static final String MAPSET_NAME = "COSGN00";

    private final UserSecurityRepository userSecurityRepository;
    private final CardDemoClock clock;

    public SignonService(UserSecurityRepository userSecurityRepository, CardDemoClock clock) {
        this.userSecurityRepository = userSecurityRepository;
        this.clock = clock;
    }

    /**
     * Renders initial sign-on screen ({@code EIBCALEN = 0} in {@code COSGN00C}).
     */
    public ScreenResponse initialScreen(CardDemoCommarea commarea, String initialMessage, MessageSeverity severity) {
        CardDemoCommarea state = commarea == null ? new CardDemoCommarea() : commarea;
        state.setToTranId(CardDemoConstants.TRAN_SIGNON);
        state.setToProgram(CardDemoConstants.PGM_SIGNON);
        state.setLastMap(MAP_NAME);
        state.setLastMapset(MAPSET_NAME);

        return ScreenResponse.builder(CardDemoConstants.PGM_SIGNON)
                .message(initialMessage == null ? "" : initialMessage)
                .messageSeverity(severity == null ? MessageSeverity.INFO : severity)
                .commarea(state)
                .field("header", buildHeader())
                .field("userId", "")
                .field("cursorField", "userId")
                .build();
    }

    /**
     * Processes {@code DFHENTER} on {@code COSGN00C} ({@code PROCESS-ENTER-KEY} +
     * {@code READ-USER-SEC-FILE}).
     */
    public ScreenResponse signon(String rawUserId, String rawPassword, CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea == null ? new CardDemoCommarea() : commarea;
        state.setLastMap(MAP_NAME);
        state.setLastMapset(MAPSET_NAME);

        if (rawUserId == null || rawUserId.trim().isEmpty()) {
            return signonError(state, MSG_ENTER_USER_ID, "userId", "", "USER_ID_REQUIRED");
        }

        String normalizedUserId = rawUserId.trim().toUpperCase(Locale.ROOT);
        state.setUserId(null);

        if (rawPassword == null || rawPassword.trim().isEmpty()) {
            return signonError(state, MSG_ENTER_PASSWORD, "password", normalizedUserId, "PASSWORD_REQUIRED");
        }

        String normalizedPassword = rawPassword.trim().toUpperCase(Locale.ROOT);

        Optional<UserSecurityEntity> found;
        try {
            found = userSecurityRepository.findById(normalizedUserId);
        } catch (DataAccessException ex) {
            return signonError(state, MSG_UNABLE_TO_VERIFY, "userId", normalizedUserId, "VERIFY_ERROR");
        }

        if (found.isEmpty()) {
            return signonError(state, MSG_USER_NOT_FOUND, "userId", normalizedUserId, "USER_NOT_FOUND");
        }

        UserSecurityEntity user = found.get();
        String storedPassword = user.getPassword() == null ? "" : user.getPassword().trim().toUpperCase(Locale.ROOT);
        if (!storedPassword.equals(normalizedPassword)) {
            return signonError(state, MSG_WRONG_PASSWORD, "password", normalizedUserId, "WRONG_PASSWORD");
        }

        String normalizedUserType = user.getUserType() == null
                ? CardDemoCommarea.USER_TYPE_USER
                : user.getUserType().trim().toUpperCase(Locale.ROOT);

        state.setFromTranId(CardDemoConstants.TRAN_SIGNON);
        state.setFromProgram(CardDemoConstants.PGM_SIGNON);
        state.setUserId(normalizedUserId);
        state.setUserType(normalizedUserType);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);

        String nextTranId = state.isAdmin()
                ? CardDemoConstants.TRAN_ADMIN_MENU
                : CardDemoConstants.TRAN_MAIN_MENU;
        String nextProgram = state.isAdmin()
                ? CardDemoConstants.PGM_ADMIN_MENU
                : CardDemoConstants.PGM_MAIN_MENU;

        state.setToTranId(nextTranId);
        state.setToProgram(nextProgram);

        return ScreenResponse.builder(nextProgram)
                .message("")
                .messageSeverity(MessageSeverity.SUCCESS)
                .commarea(state)
                .field("header", buildHeader())
                .field("userId", normalizedUserId)
                .field("userType", normalizedUserType)
                .field("firstName", user.getFirstName() == null ? "" : user.getFirstName().trim())
                .field("lastName", user.getLastName() == null ? "" : user.getLastName().trim())
                .field("targetProgram", nextProgram)
                .field("targetTranId", nextTranId)
                .field("targetUrl", MenuProgramRoutes.uiPathFor(nextProgram))
                .build();
    }

    /**
     * Processes {@code DFHPF3} on {@code COSGN00C} (or menu signoff): resets COMMAREA
     * and returns {@link CardDemoMessages#MSG_THANK_YOU}.
     */
    public ScreenResponse signoff(CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea == null ? new CardDemoCommarea() : commarea;
        state.resetForSignoff();
        state.setLastMap(MAP_NAME);
        state.setLastMapset(MAPSET_NAME);

        return ScreenResponse.builder(CardDemoConstants.PGM_SIGNON)
                .message(CardDemoMessages.MSG_THANK_YOU)
                .messageSeverity(MessageSeverity.INFO)
                .commarea(state)
                .field("header", buildHeader())
                .field("userId", "")
                .field("targetUrl", MenuProgramRoutes.uiPathFor(CardDemoConstants.PGM_SIGNON))
                .build();
    }

    /**
     * Processes any unsupported AID key ({@code WHEN OTHER}) on {@code COSGN00C}.
     */
    public ScreenResponse invalidKey(CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea == null ? new CardDemoCommarea() : commarea;
        return ScreenResponse.builder(CardDemoConstants.PGM_SIGNON)
                .message(CardDemoMessages.MSG_INVALID_KEY)
                .messageSeverity(MessageSeverity.ERROR)
                .commarea(state)
                .field("header", buildHeader())
                .field("userId", state.getUserId() == null ? "" : state.getUserId())
                .field("cursorField", "userId")
                .build();
    }

    public ScreenHeader buildHeader() {
        return ScreenHeader.of(CardDemoConstants.TRAN_SIGNON, CardDemoConstants.PGM_SIGNON, clock);
    }

    private ScreenResponse signonError(
            CardDemoCommarea state,
            String message,
            String cursorField,
            String userIdEcho,
            String code) {
        state.setToTranId(CardDemoConstants.TRAN_SIGNON);
        state.setToProgram(CardDemoConstants.PGM_SIGNON);
        return ScreenResponse.builder(CardDemoConstants.PGM_SIGNON)
                .message(message)
                .messageSeverity(MessageSeverity.ERROR)
                .commarea(state)
                .field("header", buildHeader())
                .field("userId", userIdEcho)
                .field("cursorField", cursorField)
                .fieldError(cursorField, message, code)
                .build();
    }
}
