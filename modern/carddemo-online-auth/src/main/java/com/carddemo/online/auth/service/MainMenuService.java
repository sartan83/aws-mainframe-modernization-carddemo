package com.carddemo.online.auth.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.auth.dto.MenuOptionView;
import com.carddemo.online.auth.dto.ScreenHeader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.OptionalInt;

/**
 * Port of {@code COMEN01C.cbl} (CICS Transaction {@code CM00}, BMS Mapset {@code COMEN01},
 * options table {@code COMEN02Y.cpy}).
 */
@Service
public class MainMenuService {

    public static final String MSG_INVALID_OPTION = "Please enter a valid option number...";
    public static final String MSG_ADMIN_ONLY = "No access - Admin Only option...";

    public static final String MAP_NAME = "COMEN1A";
    public static final String MAPSET_NAME = "COMEN01";

    private static final String PGM_PENDING_AUTH = "COPAUS0C";

    private final CardDemoClock clock;
    private final boolean pendingAuthInstalled;

    @Autowired
    public MainMenuService(
            CardDemoClock clock,
            @Value("${carddemo.features.pending-auth-installed:true}") boolean pendingAuthInstalled) {
        this.clock = clock;
        this.pendingAuthInstalled = pendingAuthInstalled;
    }

    public MainMenuService(CardDemoClock clock) {
        this(clock, true);
    }

    /**
     * Renders the Main Menu screen ({@code SEND-MENU-SCREEN}).
     * If unauthenticated ({@code EIBCALEN = 0}), returns redirect to {@code COSGN00C}.
     */
    public ScreenResponse displayMenu(CardDemoCommarea commarea) {
        if (commarea == null || !commarea.isAuthenticated()) {
            return unauthenticatedResponse(commarea);
        }

        commarea.setToTranId(CardDemoConstants.TRAN_MAIN_MENU);
        commarea.setToProgram(CardDemoConstants.PGM_MAIN_MENU);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);
        commarea.setLastMap(MAP_NAME);
        commarea.setLastMapset(MAPSET_NAME);

        return ScreenResponse.builder(CardDemoConstants.PGM_MAIN_MENU)
                .message("")
                .messageSeverity(MessageSeverity.INFO)
                .commarea(commarea)
                .field("header", buildHeader())
                .field("options", getMenuOptions())
                .field("optionCount", CardDemoConstants.MAIN_MENU_OPTION_COUNT)
                .field("option", "")
                .build();
    }

    /**
     * Processes {@code DFHENTER} on {@code COMEN01C} ({@code PROCESS-ENTER-KEY}).
     */
    public ScreenResponse selectOption(String rawOption, CardDemoCommarea commarea) {
        return selectOption(rawOption, commarea, CardDemoConstants.MAIN_MENU_OPTIONS);
    }

    /**
     * Package-visible overload allowing tests to verify admin-only and DUMMY option branches
     * defined in {@code COMEN01C.cbl} lines 136–176.
     */
    ScreenResponse selectOption(
            String rawOption,
            CardDemoCommarea commarea,
            List<CardDemoConstants.MenuOption> configuredOptions) {
        if (commarea == null || !commarea.isAuthenticated()) {
            return unauthenticatedResponse(commarea);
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

        // COMEN01C lines 136-143: IF CDEMO-USRTYP-USER AND CDEMO-MENU-OPT-USRTYPE(WS-OPTION) = 'A'
        if (commarea.isRegularUser() && selected.isAdminOnly()) {
            return menuError(commarea, MSG_ADMIN_ONLY, formattedOption, "ADMIN_ONLY_OPTION");
        }

        String targetProgram = selected.programName();

        // COMEN01C lines 147-168: EXEC CICS INQUIRE PROGRAM('COPAUS0C') NOHANDLE
        if (PGM_PENDING_AUTH.equals(targetProgram) && !pendingAuthInstalled) {
            String msg = "This option " + selected.name() + " is not installed...";
            return menuError(commarea, msg, formattedOption, "OPTION_NOT_INSTALLED");
        }

        // COMEN01C lines 169-176: WHEN CDEMO-MENU-OPT-PGMNAME(WS-OPTION)(1:5) = 'DUMMY'
        if (targetProgram != null && targetProgram.startsWith("DUMMY")) {
            String msg = "This option " + selected.name() + " is coming soon ...";
            return ScreenResponse.builder(CardDemoConstants.PGM_MAIN_MENU)
                    .message(msg)
                    .messageSeverity(MessageSeverity.INFO)
                    .commarea(commarea)
                    .field("header", buildHeader())
                    .field("options", getMenuOptions())
                    .field("optionCount", optionCount)
                    .field("option", formattedOption)
                    .build();
        }

        // Normal XCTL dispatch
        MenuProgramRoutes.Route route = MenuProgramRoutes.resolve(targetProgram);
        commarea.setFromTranId(CardDemoConstants.TRAN_MAIN_MENU);
        commarea.setFromProgram(CardDemoConstants.PGM_MAIN_MENU);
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
     * Processes {@code DFHPF3} on {@code COMEN01C} ({@code RETURN-TO-SIGNON-SCREEN}).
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
     * Processes unsupported AID key ({@code WHEN OTHER}) on {@code COMEN01C}.
     */
    public ScreenResponse invalidKey(CardDemoCommarea commarea) {
        if (commarea == null || !commarea.isAuthenticated()) {
            return unauthenticatedResponse(commarea);
        }
        return menuError(commarea, CardDemoMessages.MSG_INVALID_KEY, "", "INVALID_KEY");
    }

    public List<MenuOptionView> getMenuOptions() {
        return CardDemoConstants.MAIN_MENU_OPTIONS.stream()
                .map(opt -> {
                    MenuProgramRoutes.Route route = MenuProgramRoutes.resolve(opt.programName());
                    return MenuOptionView.from(opt, route.tranId(), route.uiPath());
                })
                .toList();
    }

    public ScreenHeader buildHeader() {
        return ScreenHeader.of(CardDemoConstants.TRAN_MAIN_MENU, CardDemoConstants.PGM_MAIN_MENU, clock);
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

    private ScreenResponse menuError(CardDemoCommarea commarea, String message, String optionEcho, String code) {
        commarea.setToTranId(CardDemoConstants.TRAN_MAIN_MENU);
        commarea.setToProgram(CardDemoConstants.PGM_MAIN_MENU);
        return ScreenResponse.builder(CardDemoConstants.PGM_MAIN_MENU)
                .message(message)
                .messageSeverity(MessageSeverity.ERROR)
                .commarea(commarea)
                .field("header", buildHeader())
                .field("options", getMenuOptions())
                .field("optionCount", CardDemoConstants.MAIN_MENU_OPTION_COUNT)
                .field("option", optionEcho == null ? "" : optionEcho.trim())
                .fieldError("option", message, code)
                .build();
    }
}
