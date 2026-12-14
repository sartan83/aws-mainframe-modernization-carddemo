package com.carddemo.online.users.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.users.UserAdminMessages;
import com.carddemo.online.users.dto.ScreenHeaderDto;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Shared guard, header population, and normalization helper for
 * {@code COUSR00C}–{@code COUSR03C}.
 */
@Component
class UserAdminSupport {

    private final CardDemoClock clock;

    UserAdminSupport(CardDemoClock clock) {
        this.clock = clock;
    }

    Optional<ScreenResponse> checkAdminAccess(CardDemoCommarea commarea) {
        if (commarea == null || !commarea.isAuthenticated()) {
            return Optional.of(ScreenResponse.builder(CardDemoConstants.PGM_SIGNON)
                    .message(UserAdminMessages.MSG_UNAUTHENTICATED)
                    .messageSeverity(MessageSeverity.ERROR)
                    .commarea(commarea)
                    .build());
        }
        if (!commarea.isAdmin()) {
            return Optional.of(ScreenResponse.builder(CardDemoConstants.PGM_MAIN_MENU)
                    .message(UserAdminMessages.MSG_ADMIN_REQUIRED)
                    .messageSeverity(MessageSeverity.ERROR)
                    .commarea(commarea)
                    .build());
        }
        return Optional.empty();
    }

    ScreenHeaderDto buildHeader(String tranId, String pgmName) {
        return new ScreenHeaderDto(
                CardDemoConstants.TITLE_01_TRIMMED,
                CardDemoConstants.TITLE_02_TRIMMED,
                tranId,
                pgmName,
                clock.formattedDateMmDdYy(),
                clock.formattedTimeHhMmSs());
    }

    String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    String normalizeUserType(String value) {
        return trimToEmpty(value).toUpperCase();
    }

    boolean isValidUserType(String userType) {
        return CardDemoCommarea.USER_TYPE_ADMIN.equals(userType)
                || CardDemoCommarea.USER_TYPE_USER.equals(userType);
    }

    String resolveReturnProgram(CardDemoCommarea commarea, String currentProgram) {
        String from = commarea.getFromProgram();
        if (from == null || from.isBlank() || from.equals(currentProgram)) {
            return CardDemoConstants.PGM_ADMIN_MENU;
        }
        return from;
    }

    String resolveReturnTranId(String targetProgram) {
        if (UserAdminMessages.PGM_USER_LIST.equals(targetProgram)) {
            return CardDemoConstants.TRAN_USER_LIST;
        }
        return CardDemoConstants.TRAN_ADMIN_MENU;
    }
}
