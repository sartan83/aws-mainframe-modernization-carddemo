package com.carddemo.online.users.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.users.UserAdminMessages;
import com.carddemo.online.users.dto.UserAddRequest;
import com.carddemo.online.users.dto.UserDetailDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserAddServiceTest {

    @Mock
    private UserSecurityRepository repository;

    private UserAddService service;

    @BeforeEach
    void setUp() {
        CardDemoClock clock = CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 10, 30, 0), ZoneOffset.UTC);
        service = new UserAddService(repository, new UserAdminSupport(clock));
    }

    private CardDemoCommarea adminCommarea() {
        CardDemoCommarea c = new CardDemoCommarea();
        c.setUserId("ADMIN001");
        c.setUserType(CardDemoCommarea.USER_TYPE_ADMIN);
        return c;
    }

    @Test
    void addUserSucceedsAndClearsForm() {
        when(repository.existsById("NEWUSR01")).thenReturn(false);

        ScreenResponse res = service.addUser(adminCommarea(),
                new UserAddRequest("NEWUSR01", "Alice", "Smith", "PASS1234", "u"));

        assertFalse(res.hasErrors());
        assertEquals(MessageSeverity.SUCCESS, res.getMessageSeverity());
        assertEquals("User NEWUSR01 has been added ...", res.getMessage());

        ArgumentCaptor<UserSecurityEntity> captor = ArgumentCaptor.forClass(UserSecurityEntity.class);
        verify(repository).save(captor.capture());
        assertEquals("NEWUSR01", captor.getValue().getUserId());
        assertEquals("U", captor.getValue().getUserType());

        UserDetailDto cleared = (UserDetailDto) res.getFields().get("user");
        assertEquals("", cleared.userId());
        assertEquals("", cleared.firstName());
    }

    @Test
    void addUserRejectsDuplicateUserId() {
        when(repository.existsById("ADMIN001")).thenReturn(true);

        ScreenResponse res = service.addUser(adminCommarea(),
                new UserAddRequest("ADMIN001", "Alice", "Smith", "PASS1234", "A"));

        assertTrue(res.hasErrors());
        assertEquals(UserAdminMessages.MSG_USER_ALREADY_EXISTS, res.getMessage());
        assertEquals("DUPLICATE", res.getFieldErrors().getFirst().code());
        verify(repository, never()).save(any());
    }

    @Test
    void addUserValidatesRequiredFieldsInExactCobolOrder() {
        CardDemoCommarea admin = adminCommarea();

        assertEquals(UserAdminMessages.MSG_FIRST_NAME_EMPTY,
                service.addUser(admin, new UserAddRequest("", "", "", "", "")).getMessage());
        assertEquals(UserAdminMessages.MSG_LAST_NAME_EMPTY,
                service.addUser(admin, new UserAddRequest("", "Alice", "", "", "")).getMessage());
        assertEquals(UserAdminMessages.MSG_USER_ID_EMPTY,
                service.addUser(admin, new UserAddRequest("", "Alice", "Smith", "", "")).getMessage());
        assertEquals(UserAdminMessages.MSG_PASSWORD_EMPTY,
                service.addUser(admin, new UserAddRequest("NEWUSR01", "Alice", "Smith", "", "")).getMessage());
        assertEquals(UserAdminMessages.MSG_USER_TYPE_EMPTY,
                service.addUser(admin, new UserAddRequest("NEWUSR01", "Alice", "Smith", "PASS1234", "")).getMessage());
        assertEquals(UserAdminMessages.MSG_USER_TYPE_INVALID,
                service.addUser(admin, new UserAddRequest("NEWUSR01", "Alice", "Smith", "PASS1234", "X")).getMessage());
    }

    @Test
    void addUserEnforcesAdminGuard() {
        CardDemoCommarea regular = new CardDemoCommarea();
        regular.setUserId("USER0001");
        regular.setUserType(CardDemoCommarea.USER_TYPE_USER);

        ScreenResponse res = service.addUser(regular,
                new UserAddRequest("NEWUSR01", "Alice", "Smith", "PASS1234", "U"));
        assertTrue(res.hasErrors());
        assertEquals(CardDemoConstants.PGM_MAIN_MENU, res.getNextScreen());
        verify(repository, never()).save(any());
    }

    @Test
    void clearAndBackWorkAsExpected() {
        CardDemoCommarea admin = adminCommarea();

        ScreenResponse cleared = service.clear(admin);
        assertEquals(UserAdminMessages.PGM_USER_ADD, cleared.getNextScreen());
        assertEquals("", cleared.getMessage());

        ScreenResponse back = service.back(admin);
        assertEquals(CardDemoConstants.PGM_ADMIN_MENU, back.getNextScreen());
    }
}
