package com.carddemo.online.users.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.PagingResult;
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
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class UserListServiceTest {

    @Mock
    private UserSecurityRepository repository;

    private UserListService service;
    private List<UserSecurityEntity> dataset;

    @BeforeEach
    void setUp() {
        CardDemoClock clock = CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 10, 30, 0), ZoneOffset.UTC);
        UserAdminSupport support = new UserAdminSupport(clock);
        service = new UserListService(repository, support);

        dataset = new ArrayList<>();
        for (int i = 1; i <= 25; i++) {
            String id = String.format("USER%04d", i);
            dataset.add(new UserSecurityEntity(id, "First" + i, "Last" + i, "PASS" + i, i == 1 ? "A" : "U"));
        }

        lenient().when(repository.count()).thenAnswer(inv -> (long) dataset.size());
        lenient().when(repository.findByUserIdGreaterThanEqualOrderByUserIdAsc(anyString(), any(Pageable.class)))
                .thenAnswer(inv -> {
                    String key = inv.getArgument(0);
                    Pageable pageable = inv.getArgument(1);
                    List<UserSecurityEntity> filtered = dataset.stream()
                            .filter(u -> u.getUserId().compareTo(key) >= 0)
                            .sorted(Comparator.comparing(UserSecurityEntity::getUserId))
                            .limit(pageable.getPageSize())
                            .toList();
                    return new PageImpl<>(filtered, pageable, filtered.size());
                });
        lenient().when(repository.findByUserIdLessThanEqualOrderByUserIdDesc(anyString(), any(Pageable.class)))
                .thenAnswer(inv -> {
                    String key = inv.getArgument(0);
                    Pageable pageable = inv.getArgument(1);
                    List<UserSecurityEntity> filtered = dataset.stream()
                            .filter(u -> u.getUserId().compareTo(key) <= 0)
                            .sorted(Comparator.comparing(UserSecurityEntity::getUserId).reversed())
                            .limit(pageable.getPageSize())
                            .toList();
                    return new PageImpl<>(filtered, pageable, filtered.size());
                });
    }

    private CardDemoCommarea adminCommarea() {
        CardDemoCommarea c = new CardDemoCommarea();
        c.setUserId("ADMIN001");
        c.setUserType(CardDemoCommarea.USER_TYPE_ADMIN);
        return c;
    }

    @Test
    void enterRejectsUnauthenticatedUser() {
        ScreenResponse res = service.enter(new CardDemoCommarea());
        assertEquals(CardDemoConstants.PGM_SIGNON, res.getNextScreen());
        assertTrue(res.hasErrors());
        assertEquals(UserAdminMessages.MSG_UNAUTHENTICATED, res.getMessage());
    }

    @Test
    void enterRejectsRegularUser() {
        CardDemoCommarea regular = new CardDemoCommarea();
        regular.setUserId("USER0001");
        regular.setUserType(CardDemoCommarea.USER_TYPE_USER);

        ScreenResponse res = service.enter(regular);
        assertEquals(CardDemoConstants.PGM_MAIN_MENU, res.getNextScreen());
        assertTrue(res.hasErrors());
        assertEquals(UserAdminMessages.MSG_ADMIN_REQUIRED, res.getMessage());
    }

    @Test
    @SuppressWarnings("unchecked")
    void enterLoadsFirstPageOfTenRowsAndNavigatesPf8AndPf7WithBoundaryMessages() {
        CardDemoCommarea commarea = adminCommarea();

        // Page 1 (USER0001..USER0010)
        ScreenResponse p1 = service.enter(commarea);
        assertEquals(UserAdminMessages.PGM_USER_LIST, p1.getNextScreen());
        assertFalse(p1.hasErrors());
        assertEquals("", p1.getMessage());
        PagingResult<UserSummaryDto> paging1 = (PagingResult<UserSummaryDto>) p1.getFields().get("paging");
        assertEquals(10, paging1.items().size());
        assertEquals(1, paging1.pageNumber());
        assertEquals("USER0001", paging1.firstKey());
        assertEquals("USER0010", paging1.lastKey());
        assertFalse(paging1.hasPrevious());
        assertTrue(paging1.hasNext());

        // PF7 on Page 1 -> already at top
        ScreenResponse topNotice = service.pageBackward(commarea);
        assertEquals(UserAdminMessages.MSG_ALREADY_AT_TOP, topNotice.getMessage());
        assertFalse(topNotice.hasErrors());

        // PF8 -> Page 2 (USER0011..USER0020)
        ScreenResponse p2 = service.pageForward(commarea);
        PagingResult<UserSummaryDto> paging2 = (PagingResult<UserSummaryDto>) p2.getFields().get("paging");
        assertEquals(10, paging2.items().size());
        assertEquals(2, paging2.pageNumber());
        assertEquals("USER0011", paging2.firstKey());
        assertEquals("USER0020", paging2.lastKey());
        assertTrue(paging2.hasPrevious());
        assertTrue(paging2.hasNext());
        assertEquals("", p2.getMessage());

        // PF8 -> Page 3 (USER0021..USER0025), reached bottom
        ScreenResponse p3 = service.pageForward(commarea);
        PagingResult<UserSummaryDto> paging3 = (PagingResult<UserSummaryDto>) p3.getFields().get("paging");
        assertEquals(5, paging3.items().size());
        assertEquals(3, paging3.pageNumber());
        assertEquals("USER0021", paging3.firstKey());
        assertEquals("USER0025", paging3.lastKey());
        assertFalse(paging3.hasNext());
        assertEquals(UserAdminMessages.MSG_REACHED_BOTTOM, p3.getMessage());

        // PF8 again on last page -> already at bottom
        ScreenResponse bottomNotice = service.pageForward(commarea);
        assertEquals(UserAdminMessages.MSG_ALREADY_AT_BOTTOM, bottomNotice.getMessage());
        assertFalse(bottomNotice.hasErrors());

        // PF7 from Page 3 -> Page 2 (USER0011..USER0020)
        ScreenResponse backToP2 = service.pageBackward(commarea);
        PagingResult<UserSummaryDto> backPaging2 = (PagingResult<UserSummaryDto>) backToP2.getFields().get("paging");
        assertEquals(10, backPaging2.items().size());
        assertEquals(2, backPaging2.pageNumber());
        assertEquals("USER0011", backPaging2.firstKey());
        assertEquals("USER0020", backPaging2.lastKey());
        assertEquals("", backToP2.getMessage());

        // PF7 from Page 2 -> Page 1 (USER0001..USER0010), reached top
        ScreenResponse backToP1 = service.pageBackward(commarea);
        PagingResult<UserSummaryDto> backPaging1 = (PagingResult<UserSummaryDto>) backToP1.getFields().get("paging");
        assertEquals(10, backPaging1.items().size());
        assertEquals(1, backPaging1.pageNumber());
        assertEquals("USER0001", backPaging1.firstKey());
        assertEquals("USER0010", backPaging1.lastKey());
        assertEquals(UserAdminMessages.MSG_REACHED_TOP, backToP1.getMessage());
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchStartsFromGteqUserIdAndHandlesNotFound() {
        CardDemoCommarea commarea = adminCommarea();

        ScreenResponse found = service.search(commarea, "USER0022");
        PagingResult<UserSummaryDto> paging = (PagingResult<UserSummaryDto>) found.getFields().get("paging");
        assertEquals(4, paging.items().size());
        assertEquals("USER0022", paging.firstKey());
        assertEquals("USER0025", paging.lastKey());
        assertEquals(UserAdminMessages.MSG_REACHED_BOTTOM, found.getMessage());

        ScreenResponse notFound = service.search(commarea, "ZZZZZZZZ");
        PagingResult<UserSummaryDto> empty = (PagingResult<UserSummaryDto>) notFound.getFields().get("paging");
        assertTrue(empty.isEmpty());
        assertEquals(UserAdminMessages.MSG_AT_TOP, notFound.getMessage());
    }

    @Test
    void selectLineRoutesUpdateDeleteAndRejectsInvalidCode() {
        CardDemoCommarea commarea = adminCommarea();
        service.enter(commarea);

        ScreenResponse updateRes = service.selectLine(commarea, "u", "USER0005");
        assertEquals(UserAdminMessages.PGM_USER_UPDATE, updateRes.getNextScreen());
        assertEquals("USER0005", commarea.getScreenDataValue(UserAdminMessages.KEY_USR_SELECTED));
        assertEquals(UserAdminMessages.PGM_USER_LIST, commarea.getFromProgram());

        ScreenResponse deleteRes = service.selectLine(commarea, "D", "USER0006");
        assertEquals(UserAdminMessages.PGM_USER_DELETE, deleteRes.getNextScreen());
        assertEquals("USER0006", commarea.getScreenDataValue(UserAdminMessages.KEY_USR_SELECTED));

        ScreenResponse invalidRes = service.selectLine(commarea, "X", "USER0006");
        assertEquals(UserAdminMessages.PGM_USER_LIST, invalidRes.getNextScreen());
        assertEquals(MessageSeverity.ERROR, invalidRes.getMessageSeverity());
        assertEquals(UserAdminMessages.MSG_INVALID_SELECTION, invalidRes.getMessage());
    }

    @Test
    void backAndInvalidKeyBehaveLikeCobol() {
        CardDemoCommarea commarea = adminCommarea();
        service.enter(commarea);

        ScreenResponse invalid = service.invalidKey(commarea);
        assertEquals(MessageSeverity.ERROR, invalid.getMessageSeverity());
        assertEquals(CardDemoMessages.MSG_INVALID_KEY, invalid.getMessage());

        ScreenResponse back = service.back(commarea);
        assertEquals(CardDemoConstants.PGM_ADMIN_MENU, back.getNextScreen());
        assertEquals(CardDemoConstants.PGM_ADMIN_MENU, commarea.getToProgram());
    }
}
