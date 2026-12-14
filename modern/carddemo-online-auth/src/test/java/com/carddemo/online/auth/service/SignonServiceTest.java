package com.carddemo.online.auth.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignonServiceTest {

    @Mock
    private UserSecurityRepository userSecurityRepository;

    private SignonService signonService;

    @BeforeEach
    void setUp() {
        CardDemoClock fixedClock = CardDemoClock.fixed(
                LocalDateTime.of(2026, 12, 14, 15, 30, 45), ZoneOffset.UTC);
        signonService = new SignonService(userSecurityRepository, fixedClock);
    }

    @Test
    void initialScreenPopulatesHeaderAndCommarea() {
        ScreenResponse response = signonService.initialScreen(new CardDemoCommarea(), "", MessageSeverity.INFO);

        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_SIGNON);
        assertThat(response.hasErrors()).isFalse();
        assertThat(response.getCommarea().getToTranId()).isEqualTo(CardDemoConstants.TRAN_SIGNON);
        assertThat(response.getCommarea().getToProgram()).isEqualTo(CardDemoConstants.PGM_SIGNON);
        assertThat(response.getFields().get("cursorField")).isEqualTo("userId");
    }

    @Test
    void missingUserIdReturnsExactCobolMessage() {
        ScreenResponse response = signonService.signon("   ", "PASSWORD", new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_SIGNON);
        assertThat(response.getMessage()).isEqualTo("Please enter User ID ...");
        assertThat(response.getFieldErrors()).hasSize(1);
        assertThat(response.getFieldErrors().getFirst().field()).isEqualTo("userId");
    }

    @Test
    void missingPasswordReturnsExactCobolMessage() {
        ScreenResponse response = signonService.signon("user0001", "   ", new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_SIGNON);
        assertThat(response.getMessage()).isEqualTo("Please enter Password ...");
        assertThat(response.getFieldErrors().getFirst().field()).isEqualTo("password");
        assertThat(response.getFields().get("userId")).isEqualTo("USER0001");
    }

    @Test
    void userNotFoundReturnsExactCobolMessage() {
        when(userSecurityRepository.findById("UNKNOWN1")).thenReturn(Optional.empty());

        ScreenResponse response = signonService.signon("unknown1", "password", new CardDemoCommarea());

        verify(userSecurityRepository).findById("UNKNOWN1");
        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getMessage()).isEqualTo("User not found. Try again ...");
        assertThat(response.getCommarea().isAuthenticated()).isFalse();
    }

    @Test
    void wrongPasswordReturnsExactCobolMessage() {
        UserSecurityEntity entity = new UserSecurityEntity("USER0001", "Jane", "Doe", "PASSWORD", "U");
        when(userSecurityRepository.findById("USER0001")).thenReturn(Optional.of(entity));

        ScreenResponse response = signonService.signon("user0001", "wrongpwd", new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getMessage()).isEqualTo("Wrong Password. Try again ...");
        assertThat(response.getFieldErrors().getFirst().field()).isEqualTo("password");
        assertThat(response.getCommarea().isAuthenticated()).isFalse();
    }

    @Test
    void repositoryFailureReturnsUnableToVerifyMessage() {
        when(userSecurityRepository.findById("USER0001"))
                .thenThrow(new DataAccessResourceFailureException("DB down"));

        ScreenResponse response = signonService.signon("USER0001", "PASSWORD", new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getMessage()).isEqualTo("Unable to verify the User ...");
    }

    @Test
    void regularUserRoutesToMainMenuWithCaseInsensitiveLookup() {
        UserSecurityEntity entity = new UserSecurityEntity("USER0001", "Jane", "Doe", "PASSWORD", "U");
        when(userSecurityRepository.findById("USER0001")).thenReturn(Optional.of(entity));

        ScreenResponse response = signonService.signon(" user0001 ", " password ", new CardDemoCommarea());

        assertThat(response.hasErrors()).isFalse();
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_MAIN_MENU);
        assertThat(response.getFields().get("targetUrl")).isEqualTo("/ui/comen01");

        CardDemoCommarea commarea = response.getCommarea();
        assertThat(commarea.getFromTranId()).isEqualTo("CC00");
        assertThat(commarea.getFromProgram()).isEqualTo("COSGN00C");
        assertThat(commarea.getToTranId()).isEqualTo("CM00");
        assertThat(commarea.getToProgram()).isEqualTo("COMEN01C");
        assertThat(commarea.getUserId()).isEqualTo("USER0001");
        assertThat(commarea.getUserType()).isEqualTo("U");
        assertThat(commarea.isRegularUser()).isTrue();
        assertThat(commarea.getPgmContext()).isEqualTo(CardDemoCommarea.PGM_CONTEXT_ENTER);
    }

    @Test
    void adminUserRoutesToAdminMenu() {
        UserSecurityEntity entity = new UserSecurityEntity("ADMIN001", "John", "Admin", "PASSWORD", "A");
        when(userSecurityRepository.findById("ADMIN001")).thenReturn(Optional.of(entity));

        ScreenResponse response = signonService.signon("admin001", "password", new CardDemoCommarea());

        assertThat(response.hasErrors()).isFalse();
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_ADMIN_MENU);
        assertThat(response.getFields().get("targetUrl")).isEqualTo("/ui/coadm01");

        CardDemoCommarea commarea = response.getCommarea();
        assertThat(commarea.getToTranId()).isEqualTo("CA00");
        assertThat(commarea.getToProgram()).isEqualTo("COADM01C");
        assertThat(commarea.isAdmin()).isTrue();
    }

    @Test
    void signoffResetsCommareaAndReturnsThankYouMessage() {
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId("ADMIN001");
        commarea.setUserType("A");

        ScreenResponse response = signonService.signoff(commarea);

        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_SIGNON);
        assertThat(response.getMessage()).isEqualTo(CardDemoMessages.MSG_THANK_YOU);
        assertThat(response.getCommarea().isAuthenticated()).isFalse();
        assertThat(response.getCommarea().getUserId()).isNull();
        assertThat(response.getCommarea().getUserType()).isNull();
    }

    @Test
    void invalidKeyReturnsStandardMessage() {
        ScreenResponse response = signonService.invalidKey(new CardDemoCommarea());

        assertThat(response.hasErrors()).isTrue();
        assertThat(response.getMessage()).isEqualTo(CardDemoMessages.MSG_INVALID_KEY);
    }
}
