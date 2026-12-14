package com.carddemo.online.users.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.users.UserAdminMessages;
import com.carddemo.online.users.dto.UserSummaryDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserDeleteServiceTest {

    @Mock
    private UserSecurityRepository repository;

    private UserDeleteService service;

    @BeforeEach
    void setUp() {
        CardDemoClock clock = CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 10, 30, 0), ZoneOffset.UTC);
        service = new UserDeleteService(repository, new UserAdminSupport(clock));
    }

    private CardDemoCommarea adminCommarea() {
        CardDemoCommarea c = new CardDemoCommarea();
        c.setUserId("ADMIN001");
        c.setUserType(CardDemoCommarea.USER_TYPE_ADMIN);
        return c;
    }

    @Test
    void enterAutoFetchesSelectedUserForConfirmation() {
        CardDemoCommarea admin = adminCommarea();
        admin.putScreenData(UserAdminMessages.KEY_USR_SELECTED, "USER0003");
        when(repository.findById("USER0003"))
                .thenReturn(Optional.of(new UserSecurityEntity("USER0003", "Bob", "Jones", "SECRET99", "U")));

        ScreenResponse res = service.enter(admin);
        assertFalse(res.hasErrors());
        assertEquals(UserAdminMessages.MSG_PRESS_PF5_TO_DELETE, res.getMessage());
        assertEquals(Boolean.TRUE, res.getFields().get("confirmPending"));
        UserSummaryDto user = (UserSummaryDto) res.getFields().get("user");
        assertEquals("USER0003", user.userId());
        assertEquals("Bob", user.firstName());
    }

    @Test
    void deleteUserRemovesEntityAndClearsFields() {
        CardDemoCommarea admin = adminCommarea();
        UserSecurityEntity entity = new UserSecurityEntity("USER0003", "Bob", "Jones", "SECRET99", "U");
        when(repository.findById("USER0003")).thenReturn(Optional.of(entity));

        ScreenResponse res = service.deleteUser(admin, "USER0003");
        assertFalse(res.hasErrors());
        assertEquals(MessageSeverity.SUCCESS, res.getMessageSeverity());
        assertEquals("User USER0003 has been deleted ...", res.getMessage());
        assertEquals(Boolean.FALSE, res.getFields().get("confirmPending"));
        verify(repository).delete(entity);

        UserSummaryDto cleared = (UserSummaryDto) res.getFields().get("user");
        assertEquals("", cleared.userId());
    }

    @Test
    void deleteUserHandlesBlankAndNotFound() {
        CardDemoCommarea admin = adminCommarea();

        ScreenResponse blank = service.deleteUser(admin, "");
        assertTrue(blank.hasErrors());
        assertEquals(UserAdminMessages.MSG_USER_ID_EMPTY, blank.getMessage());

        when(repository.findById("NOPE0001")).thenReturn(Optional.empty());
        ScreenResponse missing = service.deleteUser(admin, "NOPE0001");
        assertTrue(missing.hasErrors());
        assertEquals(UserAdminMessages.MSG_USER_NOT_FOUND, missing.getMessage());
        verify(repository, never()).delete(any());
    }

    @Test
    void backReturnsToFromProgramAndExitReturnsToAdminMenu() {
        CardDemoCommarea fromList = adminCommarea();
        fromList.setFromProgram(UserAdminMessages.PGM_USER_LIST);
        assertEquals(UserAdminMessages.PGM_USER_LIST, service.back(fromList).getNextScreen());

        CardDemoCommarea direct = adminCommarea();
        assertEquals(CardDemoConstants.PGM_ADMIN_MENU, service.back(direct).getNextScreen());
        assertEquals(CardDemoConstants.PGM_ADMIN_MENU, service.exit(direct).getNextScreen());
    }

    @Test
    void deleteUserEnforcesAdminGuard() {
        CardDemoCommarea regular = new CardDemoCommarea();
        regular.setUserId("USER0001");
        regular.setUserType(CardDemoCommarea.USER_TYPE_USER);

        ScreenResponse res = service.deleteUser(regular, "USER0003");
        assertTrue(res.hasErrors());
        assertEquals(CardDemoConstants.PGM_MAIN_MENU, res.getNextScreen());
        verify(repository, never()).delete(any());
    }
}
