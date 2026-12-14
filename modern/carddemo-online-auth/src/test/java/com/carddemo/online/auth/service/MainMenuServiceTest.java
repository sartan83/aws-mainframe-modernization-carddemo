package com.carddemo.online.auth.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.auth.dto.MenuOptionView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MainMenuServiceTest {

    private CardDemoClock fixedClock;
    private MainMenuService mainMenuService;

    @BeforeEach
    void setUp() {
        fixedClock = CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 15, 30, 45), ZoneOffset.UTC);
        mainMenuService = new MainMenuService(fixedClock, true);
    }

    private CardDemoCommarea authenticatedUser(String userId, String userType) {
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId(userId);
        commarea.setUserType(userType);
        return commarea;
    }

    @Test
    void unauthenticatedDisplayRedirectsToSignon() {
        ScreenResponse response = mainMenuService.displayMenu(new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_SIGNON);
    }

    @Test
    @SuppressWarnings("unchecked")
    void displayMenuReturnsAllElevenOptionsAndSetsReenterContext() {
        CardDemoCommarea commarea = authenticatedUser("USER0001", "U");

        ScreenResponse response = mainMenuService.displayMenu(commarea);

        assertThat(response.hasErrors()).isFalse();
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_MAIN_MENU);
        assertThat(commarea.isReenter()).isTrue();
        List<MenuOptionView> options = (List<MenuOptionView>) response.getFields().get("options");
        assertThat(options).hasSize(11);
        assertThat(options.getFirst().displayText()).isEqualTo("01. Account View");
        assertThat(options.getLast().displayText()).isEqualTo("11. Pending Authorization View");
    }

    @Test
    void dispatchesAllElevenOptionsToExactCobolPrograms() {
        for (CardDemoConstants.MenuOption expected : CardDemoConstants.MAIN_MENU_OPTIONS) {
            CardDemoCommarea commarea = authenticatedUser("USER0001", "U");
            ScreenResponse response = mainMenuService.selectOption(String.valueOf(expected.number()), commarea);

            assertThat(response.hasErrors()).isFalse();
            assertThat(response.getNextScreen()).isEqualTo(expected.programName());
            assertThat(commarea.getFromTranId()).isEqualTo("CM00");
            assertThat(commarea.getFromProgram()).isEqualTo("COMEN01C");
            assertThat(commarea.getToProgram()).isEqualTo(expected.programName());
            assertThat(commarea.getPgmContext()).isEqualTo(CardDemoCommarea.PGM_CONTEXT_ENTER);
        }
    }

    @Test
    void invalidOptionReturnsExactCobolErrorMessage() {
        CardDemoCommarea commarea = authenticatedUser("USER0001", "U");

        for (String invalid : List.of("", "0", "12", "AB", "101")) {
            ScreenResponse response = mainMenuService.selectOption(invalid, commarea);
            assertThat(response.hasErrors()).isTrue();
            assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_MAIN_MENU);
            assertThat(response.getMessage()).isEqualTo("Please enter a valid option number...");
        }
    }

    @Test
    void regularUserBlockedFromAdminOnlyOption() {
        CardDemoCommarea commarea = authenticatedUser("USER0001", "U");
        List<CardDemoConstants.MenuOption> custom = List.of(
                new CardDemoConstants.MenuOption(1, "Admin Feature", "COUSR00C", "A")
        );

        ScreenResponse response = mainMenuService.selectOption("1", commarea, custom);

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getMessage()).isEqualTo("No access - Admin Only option...");
    }

    @Test
    void pendingAuthNotInstalledReturnsErrorMessage() {
        MainMenuService withoutPendingAuth = new MainMenuService(fixedClock, false);
        CardDemoCommarea commarea = authenticatedUser("USER0001", "U");

        ScreenResponse response = withoutPendingAuth.selectOption("11", commarea);

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_MAIN_MENU);
        assertThat(response.getMessage()).isEqualTo("This option Pending Authorization View is not installed...");
    }

    @Test
    void dummyProgramReturnsComingSoonInfoMessage() {
        CardDemoCommarea commarea = authenticatedUser("USER0001", "U");
        List<CardDemoConstants.MenuOption> custom = List.of(
                new CardDemoConstants.MenuOption(1, "Future Option", "DUMMY01C", "U")
        );

        ScreenResponse response = mainMenuService.selectOption("01", commarea, custom);

        assertThat(response.hasErrors()).isFalse();
        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.INFO);
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_MAIN_MENU);
        assertThat(response.getMessage()).contains("coming soon");
    }

    @Test
    void signoffResetsCommareaAndInvalidKeyReturnsStandardMessage() {
        CardDemoCommarea commarea = authenticatedUser("USER0001", "U");
        ScreenResponse invalidKey = mainMenuService.invalidKey(commarea);
        assertThat(invalidKey.hasErrors()).isTrue();
        assertThat(invalidKey.getMessage()).isEqualTo(CardDemoMessages.MSG_INVALID_KEY);

        ScreenResponse signoff = mainMenuService.signoff(commarea);
        assertThat(signoff.getNextScreen()).isEqualTo(CardDemoConstants.PGM_SIGNON);
        assertThat(signoff.getCommarea().isAuthenticated()).isFalse();
    }
}
