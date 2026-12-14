package com.carddemo.security;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.auth.dto.SignonRequest;
import com.carddemo.online.auth.service.AdminMenuService;
import com.carddemo.online.auth.service.MainMenuService;
import com.carddemo.online.auth.service.SignonService;
import com.carddemo.online.auth.web.AuthRestController;
import com.carddemo.online.auth.web.AuthWebController;
import com.carddemo.online.auth.web.SessionCommareaHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Security hardening checks on CardDemo authentication and HTTP session/COMMAREA handling.
 */
class AuthSessionHardeningTest {

    private UserSecurityRepository userSecurityRepository;
    private SignonService signonService;
    private MainMenuService mainMenuService;
    private AdminMenuService adminMenuService;
    private AuthRestController authRestController;
    private AuthWebController authWebController;

    @BeforeEach
    void setUp() {
        userSecurityRepository = mock(UserSecurityRepository.class);
        CardDemoClock fixedClock = new CardDemoClock(
                Clock.fixed(Instant.parse("2026-12-14T12:00:00Z"), ZoneOffset.UTC));

        UserSecurityEntity regularUser = new UserSecurityEntity();
        regularUser.setUserId("USER0001");
        regularUser.setPassword("PASSWORD");
        regularUser.setFirstName("Jane");
        regularUser.setLastName("Doe");
        regularUser.setUserType(CardDemoCommarea.USER_TYPE_USER);

        UserSecurityEntity adminUser = new UserSecurityEntity();
        adminUser.setUserId("ADMIN001");
        adminUser.setPassword("ADMINPWD");
        adminUser.setFirstName("Root");
        adminUser.setLastName("Admin");
        adminUser.setUserType(CardDemoCommarea.USER_TYPE_ADMIN);

        when(userSecurityRepository.findById("USER0001")).thenReturn(Optional.of(regularUser));
        when(userSecurityRepository.findById("ADMIN001")).thenReturn(Optional.of(adminUser));
        when(userSecurityRepository.findById("UNKNOWN1")).thenReturn(Optional.empty());

        signonService = new SignonService(userSecurityRepository, fixedClock);
        mainMenuService = new MainMenuService(fixedClock, true);
        adminMenuService = new AdminMenuService(fixedClock);
        authRestController = new AuthRestController(signonService);
        authWebController = new AuthWebController(signonService, mainMenuService, adminMenuService);
    }

    @Test
    void unauthenticatedSessionIsBlockedFromMainAndAdminMenus() {
        MockHttpSession session = new MockHttpSession();

        String mainMenuView = authWebController.showMainMenu(session, new ExtendedModelMap());
        assertThat(mainMenuView).isEqualTo("redirect:/ui/cosgn00");

        String adminMenuView = authWebController.showAdminMenu(
                session, new ExtendedModelMap(), new RedirectAttributesModelMap());
        assertThat(adminMenuView).isEqualTo("redirect:/ui/cosgn00");

        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        assertThat(commarea.isAuthenticated()).isFalse();
        assertThat(commarea.isAdmin()).isFalse();
    }

    @Test
    void regularUserCannotAccessAdminMenuOrElevatePrivileges() {
        MockHttpSession session = new MockHttpSession();
        ResponseEntity<ScreenResponse> login = authRestController.signon(
                new SignonRequest("USER0001", "PASSWORD", "ENTER"), session);

        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody()).isNotNull();
        assertThat(login.getBody().getCommarea().isAuthenticated()).isTrue();
        assertThat(login.getBody().getCommarea().isAdmin()).isFalse();

        ScreenResponse adminDisplay = adminMenuService.displayMenu(SessionCommareaHelper.getOrCreate(session));
        assertThat(adminDisplay.getNextScreen()).isEqualTo(CardDemoConstants.PGM_MAIN_MENU);
        assertThat(adminDisplay.getMessage()).isEqualTo(AdminMenuService.MSG_ADMIN_ONLY);

        String adminView = authWebController.showAdminMenu(
                session, new ExtendedModelMap(), new RedirectAttributesModelMap());
        assertThat(adminView).isEqualTo("redirect:/ui/comen01");
    }

    @Test
    void invalidCredentialsReturnUnauthorizedAndNeverLeakPassword() {
        MockHttpSession session = new MockHttpSession();
        String secretAttempt = "SUPERSECRET99";

        ResponseEntity<ScreenResponse> wrongPass = authRestController.signon(
                new SignonRequest("USER0001", secretAttempt, "ENTER"), session);
        assertThat(wrongPass.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(wrongPass.getBody()).isNotNull();
        assertThat(wrongPass.getBody().getCommarea().isAuthenticated()).isFalse();
        assertThat(wrongPass.getBody().getMessage()).doesNotContain(secretAttempt);
        assertNoValueContains(wrongPass.getBody().getFields(), secretAttempt);

        ResponseEntity<ScreenResponse> unknownUser = authRestController.signon(
                new SignonRequest("UNKNOWN1", secretAttempt, "ENTER"), session);
        assertThat(unknownUser.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unknownUser.getBody()).isNotNull();
        assertThat(unknownUser.getBody().getCommarea().isAuthenticated()).isFalse();
        assertNoValueContains(unknownUser.getBody().getFields(), secretAttempt);

        ResponseEntity<ScreenResponse> blankCreds = authRestController.signon(
                new SignonRequest("   ", "", "ENTER"), session);
        assertThat(blankCreds.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(blankCreds.getBody()).isNotNull();
        assertThat(blankCreds.getBody().getCommarea().isAuthenticated()).isFalse();
    }

    @Test
    void successfulSignonNeverEchoesPasswordInResponse() {
        MockHttpSession session = new MockHttpSession();
        ResponseEntity<ScreenResponse> login = authRestController.signon(
                new SignonRequest("ADMIN001", "ADMINPWD", "ENTER"), session);

        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login.getBody()).isNotNull();
        assertNoValueContains(login.getBody().getFields(), "ADMINPWD");
        assertThat(login.getBody().getMessage()).doesNotContain("ADMINPWD");
    }

    @Test
    void signoffClearsSessionCommareaAndRevokesMenuAccess() {
        MockHttpSession session = new MockHttpSession();
        authRestController.signon(new SignonRequest("ADMIN001", "ADMINPWD", "ENTER"), session);
        assertThat(SessionCommareaHelper.getOrCreate(session).isAuthenticated()).isTrue();
        assertThat(SessionCommareaHelper.getOrCreate(session).isAdmin()).isTrue();

        ResponseEntity<ScreenResponse> signoff = authRestController.signoff(session);
        assertThat(signoff.getStatusCode()).isEqualTo(HttpStatus.OK);

        CardDemoCommarea afterSignoff = SessionCommareaHelper.getOrCreate(session);
        assertThat(afterSignoff.isAuthenticated()).isFalse();
        assertThat(afterSignoff.isAdmin()).isFalse();
        assertThat(afterSignoff.getUserId()).isNullOrEmpty();

        String adminView = authWebController.showAdminMenu(
                session, new ExtendedModelMap(), new RedirectAttributesModelMap());
        assertThat(adminView).isEqualTo("redirect:/ui/cosgn00");
    }

    @Test
    void concurrentHttpSessionsAreStrictlyIsolated() {
        MockHttpSession adminSession = new MockHttpSession();
        MockHttpSession guestSession = new MockHttpSession();

        authRestController.signon(new SignonRequest("ADMIN001", "ADMINPWD", "ENTER"), adminSession);

        CardDemoCommarea adminCommarea = SessionCommareaHelper.getOrCreate(adminSession);
        CardDemoCommarea guestCommarea = SessionCommareaHelper.getOrCreate(guestSession);

        assertThat(adminCommarea.isAuthenticated()).isTrue();
        assertThat(adminCommarea.isAdmin()).isTrue();
        assertThat(guestCommarea.isAuthenticated()).isFalse();
        assertThat(guestCommarea.isAdmin()).isFalse();
        assertThat(guestCommarea).isNotSameAs(adminCommarea);
    }

    @Test
    void allAuthAndMenuRedirectTargetsAreSafeInternalPaths() {
        MockHttpSession userSession = new MockHttpSession();
        ResponseEntity<ScreenResponse> userLogin = authRestController.signon(
                new SignonRequest("USER0001", "PASSWORD", "ENTER"), userSession);
        assertSafeInternalRedirect(String.valueOf(userLogin.getBody().getFields().get("targetUrl")));

        MockHttpSession adminSession = new MockHttpSession();
        ResponseEntity<ScreenResponse> adminLogin = authRestController.signon(
                new SignonRequest("ADMIN001", "ADMINPWD", "ENTER"), adminSession);
        assertSafeInternalRedirect(String.valueOf(adminLogin.getBody().getFields().get("targetUrl")));

        for (int opt = 1; opt <= CardDemoConstants.MAIN_MENU_OPTION_COUNT; opt++) {
            ScreenResponse res = mainMenuService.selectOption(
                    String.valueOf(opt), SessionCommareaHelper.getOrCreate(userSession));
            Object targetUrl = res.getFields().get("targetUrl");
            if (targetUrl != null) {
                assertSafeInternalRedirect(String.valueOf(targetUrl));
            }
        }

        for (int opt = 1; opt <= CardDemoConstants.ADMIN_MENU_OPTION_COUNT; opt++) {
            ScreenResponse res = adminMenuService.selectOption(
                    String.valueOf(opt), SessionCommareaHelper.getOrCreate(adminSession));
            Object targetUrl = res.getFields().get("targetUrl");
            if (targetUrl != null) {
                assertSafeInternalRedirect(String.valueOf(targetUrl));
            }
        }
    }

    private static void assertNoValueContains(Map<String, Object> fields, String forbidden) {
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            assertThat(String.valueOf(entry.getValue()))
                    .as("Field '%s' must not contain sensitive credential", entry.getKey())
                    .doesNotContainIgnoringCase(forbidden);
        }
    }

    private static void assertSafeInternalRedirect(String targetUrl) {
        assertThat(targetUrl)
                .as("Redirect target must be a relative internal /ui/ path without protocol or CRLF")
                .startsWith("/ui/")
                .doesNotStartWith("//")
                .doesNotContain("://")
                .doesNotContain("\r")
                .doesNotContain("\n");
    }
}
