package com.carddemo.online.auth.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.auth.dto.MenuOptionView;
import com.carddemo.online.auth.dto.ScreenHeader;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.OptionalInt;

/**
 * Port of {@code COADM01C.cbl} (CICS Transaction {@code CA00}, BMS Mapset {@code COADM01},
 * options table {@code COADM02Y.cpy}).
 */
@Service
public class AdminMenuService {

    public static final String MSG_INVALID_OPTION = "Please enter a valid option number...";
    public static final String MSG_OPTION_NOT_INSTALLED = "This option is not installed ...";
    public static final String MSG_ADMIN_ONLY = "No access - Admin Only option...";

    public static final String MAP_NAME = "COADM1A";
    public static final String MAPSET_NAME = "COADM01";

    private final CardDemoClock clock;

    public AdminMenuService(CardDemoClock clock) {
        this.clock = clock;
    }

    /**
     * Renders the Admin Menu screen ({@code SEND-MENU-SCREEN}).
     * Unauthenticated callers are routed back to {@code COSGN00C}; non-admin users are
     * rejected with {@link #MSG_ADMIN_ONLY} and routed to {@code COMEN01C}.
     */
    public ScreenResponse displayMenu(CardDemoCommarea commarea) {
        if (commarea == null || !commarea.isAuthenticated()) {
            return unauthenticatedResponse(commarea);
        }
        if (!commarea.isAdmin()) {
            return nonAdminResponse(commarea);
        }

        commarea.setToTranId(CardDemoConstants.TRAN_ADMIN_MENU);
        commarea.setToProgram(CardDemoConstants.PGM_ADMIN_MENU);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);
        commarea.setLastMap(MAP_NAME);
        commarea.setLastMapset(MAPSET_NAME);

        return ScreenResponse.builder(CardDemoConstants.PGM_ADMIN_MENU)
                .message("")
                .messageSeverity(MessageSeverity.INFO)
                .commarea(commarea)
                .field("header", buildHeader())
                .field("options", getMenuOptions())
                .field("optionCount", CardDemoConstants.ADMIN_MENU_OPTION_COUNT)
                .field("option", "")
                .build();
    }

    /**
     * Processes {@code DFHENTER} on {@code COADM01C} ({@code PROCESS-ENTER-KEY}).
     */
    public ScreenResponse selectOption(String rawOption, CardDemoCommarea commarea) {
        return selectOption(rawOption, commarea, CardDemoConstants.ADMIN_MENU_OPTIONS);
    }

    /**
     * Package-visible overload allowing tests to exercise {@code DUMMY} / {@code PGMIDERR}
     * fallback paths from {@code COADM01C.cbl} lines 141–157.
     */
    ScreenResponse selectOption(
            String rawOption,
            CardDemoCommarea commarea,
            List<CardDemoConstants.MenuOption> configuredOptions) {
        if (commarea == null || !commarea.isAuthenticated()) {
            return unauthenticatedResponse(commarea);
        }
        if (!commarea.isAdmin()) {
            return nonAdminResponse(commarea);
        }

        commarea.setLastMap(MAP_NAME);
        commarea.setLastMapset(MAPSET_NAME);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        int optionCount = configuredOptions.size();
        OptionalInt parsed = MenuOptionParser.parse(rawOption, optionCount);
        if (parsed.isEmpty()) {
            return menuError(commarea, MSG_INVALID_OPTION, rawOption, "INVALID_OPTION");
        }

        int optionNumber = parsed.getAsInt();
        CardDemoConstants.MenuOption selected = configuredOptions.stream()
                .filter(opt -> opt.number() == optionNumber)
                .findFirst()
                .orElse(null);
        if (selected == null) {
            return menuError(commarea, MSG_INVALID_OPTION, rawOption, "INVALID_OPTION");
        }

        String formattedOption = String.format("%02d", optionNumber);
        String targetProgram = selected.programName();

        // COADM01C lines 141-157: DUMMY or PGMIDERR -> 'This option is not installed ...'
        if (targetProgram == null || targetProgram.isBlank() || targetProgram.startsWith("DUMMY")) {
            return ScreenResponse.builder(CardDemoConstants.PGM_ADMIN_MENU)
                    .message(MSG_OPTION_NOT_INSTALLED)
                    .messageSeverity(MessageSeverity.INFO)
                    .commarea(commarea)
                    .field("header", buildHeader())
                    .field("options", getMenuOptions())
                    .field("optionCount", optionCount)
                    .field("option", formattedOption)
                    .build();
        }

        MenuProgramRoutes.Route route = MenuProgramRoutes.resolve(targetProgram);
        commarea.setFromTranId(CardDemoConstants.TRAN_ADMIN_MENU);
        commarea.setFromProgram(CardDemoConstants.PGM_ADMIN_MENU);
        commarea.setToTranId(route.tranId());
        commarea.setToProgram(route.programName());
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);

        return ScreenResponse.builder(route.programName())
                .message("")
                .messageSeverity(MessageSeverity.SUCCESS)
                .commarea(commarea)
                .field("header", buildHeader())
                .field("options", getMenuOptions())
                .field("optionCount", optionCount)
                .field("selectedOption", optionNumber)
                .field("option", formattedOption)
                .field("targetProgram", route.programName())
                .field("targetTranId", route.tranId())
                .field("targetUrl", route.uiPath())
                .build();
    }

    /**
     * Processes {@code DFHPF3} on {@code COADM01C} ({@code RETURN-TO-SIGNON-SCREEN}).
     */
    public ScreenResponse signoff(CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea == null ? new CardDemoCommarea() : commarea;
        state.resetForSignoff();
        state.setLastMap(SignonService.MAP_NAME);
        state.setLastMapset(SignonService.MAPSET_NAME);

        return ScreenResponse.builder(CardDemoConstants.PGM_SIGNON)
                .message(CardDemoMessages.MSG_THANK_YOU)
                .messageSeverity(MessageSeverity.INFO)
                .commarea(state)
                .field("targetProgram", CardDemoConstants.PGM_SIGNON)
                .field("targetTranId", CardDemoConstants.TRAN_SIGNON)
                .field("targetUrl", MenuProgramRoutes.uiPathFor(CardDemoConstants.PGM_SIGNON))
                .build();
    }

    /**
     * Processes unsupported AID key ({@code WHEN OTHER}) on {@code COADM01C}.
     */
    public ScreenResponse invalidKey(CardDemoCommarea commarea) {
        if (commarea == null || !commarea.isAuthenticated()) {
            return unauthenticatedResponse(commarea);
        }
        if (!commarea.isAdmin()) {
            return nonAdminResponse(commarea);
        }
        return menuError(commarea, CardDemoMessages.MSG_INVALID_KEY, "", "INVALID_KEY");
    }

    public List<MenuOptionView> getMenuOptions() {
        return CardDemoConstants.ADMIN_MENU_OPTIONS.stream()
                .map(opt -> {
                    MenuProgramRoutes.Route route = MenuProgramRoutes.resolve(opt.programName());
                    return MenuOptionView.from(opt, route.tranId(), route.uiPath());
                })
                .toList();
    }

    public ScreenHeader buildHeader() {
        return ScreenHeader.of(CardDemoConstants.TRAN_ADMIN_MENU, CardDemoConstants.PGM_ADMIN_MENU, clock);
    }

    private ScreenResponse unauthenticatedResponse(CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea == null ? new CardDemoCommarea() : commarea;
        state.setFromProgram(CardDemoConstants.PGM_SIGNON);
        state.setToTranId(CardDemoConstants.TRAN_SIGNON);
        state.setToProgram(CardDemoConstants.PGM_SIGNON);
        return ScreenResponse.builder(CardDemoConstants.PGM_SIGNON)
                .message(SignonService.MSG_ENTER_USER_ID)
                .messageSeverity(MessageSeverity.ERROR)
                .commarea(state)
                .field("targetProgram", CardDemoConstants.PGM_SIGNON)
                .field("targetUrl", MenuProgramRoutes.uiPathFor(CardDemoConstants.PGM_SIGNON))
                .build();
    }

    private ScreenResponse nonAdminResponse(CardDemoCommarea commarea) {
        return ScreenResponse.builder(CardDemoConstants.PGM_MAIN_MENU)
                .message(MSG_ADMIN_ONLY)
                .messageSeverity(MessageSeverity.ERROR)
                .commarea(commarea)
                .field("targetProgram", CardDemoConstants.PGM_MAIN_MENU)
                .field("targetUrl", MenuProgramRoutes.uiPathFor(CardDemoConstants.PGM_MAIN_MENU))
                .build();
    }

    private ScreenResponse menuError(CardDemoCommarea commarea, String message, String optionEcho, String code) {
        commarea.setToTranId(CardDemoConstants.TRAN_ADMIN_MENU);
        commarea.setToProgram(CardDemoConstants.PGM_ADMIN_MENU);
        return ScreenResponse.builder(CardDemoConstants.PGM_ADMIN_MENU)
                .message(message)
                .messageSeverity(MessageSeverity.ERROR)
                .commarea(commarea)
                .field("header", buildHeader())
                .field("options", getMenuOptions())
                .field("optionCount", CardDemoConstants.ADMIN_MENU_OPTION_COUNT)
                .field("option", optionEcho == null ? "" : optionEcho.trim())
                .fieldError("option", message, code)
                .build();
    }
}
