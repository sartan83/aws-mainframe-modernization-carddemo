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

class AdminMenuServiceTest {

    private AdminMenuService adminMenuService;

    @BeforeEach
    void setUp() {
        CardDemoClock fixedClock = CardDemoClock.fixed(
                LocalDateTime.of(2026, 12, 14, 15, 30, 45), ZoneOffset.UTC);
        adminMenuService = new AdminMenuService(fixedClock);
    }

    private CardDemoCommarea userCommarea(String userId, String userType) {
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId(userId);
        commarea.setUserType(userType);
        return commarea;
    }

    @Test
    void unauthenticatedDisplayRedirectsToSignon() {
        ScreenResponse response = adminMenuService.displayMenu(new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_SIGNON);
    }

    @Test
    void regularUserRejectedFromAdminMenu() {
        CardDemoCommarea commarea = userCommarea("USER0001", "U");

        ScreenResponse response = adminMenuService.displayMenu(commarea);

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_MAIN_MENU);
        assertThat(response.getMessage()).isEqualTo("No access - Admin Only option...");
    }

    @Test
    @SuppressWarnings("unchecked")
    void displayMenuReturnsAllSixAdminOptions() {
        CardDemoCommarea commarea = userCommarea("ADMIN001", "A");

        ScreenResponse response = adminMenuService.displayMenu(commarea);

        assertThat(response.hasErrors()).isFalse();
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_ADMIN_MENU);
        assertThat(commarea.isReenter()).isTrue();
        List<MenuOptionView> options = (List<MenuOptionView>) response.getFields().get("options");
        assertThat(options).hasSize(6);
        assertThat(options.getFirst().displayText()).isEqualTo("01. User List (Security)");
        assertThat(options.getLast().displayText()).isEqualTo("06. Transaction Type Maintenance (Db2)");
    }

    @Test
    void dispatchesAllSixAdminOptionsToExactCobolPrograms() {
        for (CardDemoConstants.MenuOption expected : CardDemoConstants.ADMIN_MENU_OPTIONS) {
            CardDemoCommarea commarea = userCommarea("ADMIN001", "A");
            ScreenResponse response = adminMenuService.selectOption(String.valueOf(expected.number()), commarea);

            assertThat(response.hasErrors()).isFalse();
            assertThat(response.getNextScreen()).isEqualTo(expected.programName());
            assertThat(commarea.getFromTranId()).isEqualTo("CA00");
            assertThat(commarea.getFromProgram()).isEqualTo("COADM01C");
            assertThat(commarea.getToProgram()).isEqualTo(expected.programName());
            assertThat(commarea.getPgmContext()).isEqualTo(CardDemoCommarea.PGM_CONTEXT_ENTER);
        }
    }

    @Test
    void invalidOptionReturnsExactCobolErrorMessage() {
        CardDemoCommarea commarea = userCommarea("ADMIN001", "A");

        for (String invalid : List.of("", "0", "7", "XY", "99")) {
            ScreenResponse response = adminMenuService.selectOption(invalid, commarea);
            assertThat(response.hasErrors()).isTrue();
            assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_ADMIN_MENU);
            assertThat(response.getMessage()).isEqualTo("Please enter a valid option number...");
        }
    }

    @Test
    void dummyOptionReturnsNotInstalledMessage() {
        CardDemoCommarea commarea = userCommarea("ADMIN001", "A");
        List<CardDemoConstants.MenuOption> custom = List.of(
                new CardDemoConstants.MenuOption(1, "Uninstalled", "DUMMY99C", "A")
        );

        ScreenResponse response = adminMenuService.selectOption("1", commarea, custom);

        assertThat(response.hasErrors()).isFalse();
        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.INFO);
        assertThat(response.getMessage()).isEqualTo("This option is not installed ...");
    }

    @Test
    void signoffAndInvalidKeyBehaveFaithfully() {
        CardDemoCommarea commarea = userCommarea("ADMIN001", "A");
        ScreenResponse invalidKey = adminMenuService.invalidKey(commarea);
        assertThat(invalidKey.hasErrors()).isTrue();
        assertThat(invalidKey.getMessage()).isEqualTo(CardDemoMessages.MSG_INVALID_KEY);

        ScreenResponse signoff = adminMenuService.signoff(commarea);
        assertThat(signoff.getNextScreen()).isEqualTo(CardDemoConstants.PGM_SIGNON);
        assertThat(signoff.getCommarea().isAuthenticated()).isFalse();
    }
}
