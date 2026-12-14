package com.carddemo.online.users.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.users.UserAdminMessages;
import com.carddemo.online.users.dto.UserDetailDto;
import com.carddemo.online.users.dto.UserUpdateRequest;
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
class UserUpdateServiceTest {

    @Mock
    private UserSecurityRepository repository;

    private UserUpdateService service;

    @BeforeEach
    void setUp() {
        CardDemoClock clock = CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 10, 30, 0), ZoneOffset.UTC);
        service = new UserUpdateService(repository, new UserAdminSupport(clock));
    }

    private CardDemoCommarea adminCommarea() {
        CardDemoCommarea c = new CardDemoCommarea();
        c.setUserId("ADMIN001");
        c.setUserType(CardDemoCommarea.USER_TYPE_ADMIN);
        return c;
    }

    @Test
    void enterAutoFetchesSelectedUserFromCommarea() {
        CardDemoCommarea admin = adminCommarea();
        admin.putScreenData(UserAdminMessages.KEY_USR_SELECTED, "USER0002");
        when(repository.findById("USER0002"))
                .thenReturn(Optional.of(new UserSecurityEntity("USER0002", "Jane", "Doe", "PASS1234", "U")));

        ScreenResponse res = service.enter(admin);
        assertFalse(res.hasErrors());
        assertEquals(UserAdminMessages.MSG_PRESS_PF5_TO_SAVE, res.getMessage());
        UserDetailDto user = (UserDetailDto) res.getFields().get("user");
        assertEquals("USER0002", user.userId());
        assertEquals("Jane", user.firstName());
    }

    @Test
    void fetchUserHandlesBlankAndNotFound() {
        CardDemoCommarea admin = adminCommarea();

        ScreenResponse blank = service.fetchUser(admin, "   ");
        assertTrue(blank.hasErrors());
        assertEquals(UserAdminMessages.MSG_USER_ID_EMPTY, blank.getMessage());

        when(repository.findById("NOPE0001")).thenReturn(Optional.empty());
        ScreenResponse missing = service.fetchUser(admin, "NOPE0001");
        assertTrue(missing.hasErrors());
        assertEquals(UserAdminMessages.MSG_USER_NOT_FOUND, missing.getMessage());
        assertEquals("NOT_FOUND", missing.getFieldErrors().getFirst().code());
    }

    @Test
    void updateUserDetectsUnchangedFieldsAndRejectsNoOpUpdate() {
        CardDemoCommarea admin = adminCommarea();
        when(repository.findById("USER0002"))
                .thenReturn(Optional.of(new UserSecurityEntity("USER0002", "Jane", "Doe", "PASS1234", "U")));

        ScreenResponse res = service.updateUser(admin,
                new UserUpdateRequest("USER0002", "Jane", "Doe", "PASS1234", "U"));

        assertTrue(res.hasErrors());
        assertEquals(UserAdminMessages.MSG_PLEASE_MODIFY, res.getMessage());
        verify(repository, never()).save(any());
    }

    @Test
    void updateUserPersistsChangesAndReturnsSuccessMessage() {
        CardDemoCommarea admin = adminCommarea();
        UserSecurityEntity entity = new UserSecurityEntity("USER0002", "Jane", "Doe", "PASS1234", "U");
        when(repository.findById("USER0002")).thenReturn(Optional.of(entity));

        ScreenResponse res = service.updateUser(admin,
                new UserUpdateRequest("USER0002", "Janet", "Doe", "PASS1234", "A"));

        assertFalse(res.hasErrors());
        assertEquals(MessageSeverity.SUCCESS, res.getMessageSeverity());
        assertEquals("User USER0002 has been updated ...", res.getMessage());
        verify(repository).save(entity);
        assertEquals("Janet", entity.getFirstName());
        assertEquals("A", entity.getUserType());
    }

    @Test
    void updateUserValidatesRequiredFieldsInCobolOrder() {
        CardDemoCommarea admin = adminCommarea();
        assertEquals(UserAdminMessages.MSG_USER_ID_EMPTY,
                service.updateUser(admin, new UserUpdateRequest("", "A", "B", "C", "U")).getMessage());
        assertEquals(UserAdminMessages.MSG_FIRST_NAME_EMPTY,
                service.updateUser(admin, new UserUpdateRequest("USER0002", "", "B", "C", "U")).getMessage());
        assertEquals(UserAdminMessages.MSG_LAST_NAME_EMPTY,
                service.updateUser(admin, new UserUpdateRequest("USER0002", "A", "", "C", "U")).getMessage());
        assertEquals(UserAdminMessages.MSG_PASSWORD_EMPTY,
                service.updateUser(admin, new UserUpdateRequest("USER0002", "A", "B", "", "U")).getMessage());
        assertEquals(UserAdminMessages.MSG_USER_TYPE_EMPTY,
                service.updateUser(admin, new UserUpdateRequest("USER0002", "A", "B", "C", "")).getMessage());
    }

    @Test
    void saveAndExitReturnsToFromProgramOrAdminMenu() {
        CardDemoCommarea fromList = adminCommarea();
        fromList.setFromProgram(UserAdminMessages.PGM_USER_LIST);
        UserSecurityEntity entity = new UserSecurityEntity("USER0002", "Jane", "Doe", "PASS1234", "U");
        when(repository.findById("USER0002")).thenReturn(Optional.of(entity));

        ScreenResponse res = service.saveAndExit(fromList,
                new UserUpdateRequest("USER0002", "Janet", "Doe", "PASS1234", "U"));
        assertEquals(UserAdminMessages.PGM_USER_LIST, res.getNextScreen());
        verify(repository).save(entity);

        CardDemoCommarea direct = adminCommarea();
        ScreenResponse res2 = service.saveAndExit(direct, null);
        assertEquals(CardDemoConstants.PGM_ADMIN_MENU, res2.getNextScreen());
    }
}
