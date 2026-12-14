package com.carddemo.online.users.web;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.users.TestUsersApplication;
import com.carddemo.online.users.UserAdminMessages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = TestUsersApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("users-unit-test")
class UserAdminWebControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserSecurityRepository repository;

    private List<UserSecurityEntity> dataset;

    @BeforeEach
    void setUp() {
        dataset = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            String id = String.format("USER%04d", i);
            dataset.add(new UserSecurityEntity(id, "First" + i, "Last" + i, "PASS" + i, i == 1 ? "A" : "U"));
        }

        when(repository.count()).thenAnswer(inv -> (long) dataset.size());
        when(repository.findByUserIdGreaterThanEqualOrderByUserIdAsc(anyString(), any(Pageable.class)))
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
        when(repository.findByUserIdLessThanEqualOrderByUserIdDesc(anyString(), any(Pageable.class)))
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

    private MockHttpSession adminSession() {
        MockHttpSession session = new MockHttpSession();
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId("ADMIN001");
        commarea.setUserType(CardDemoCommarea.USER_TYPE_ADMIN);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);
        return session;
    }

    private MockHttpSession regularSession() {
        MockHttpSession session = new MockHttpSession();
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId("USER0002");
        commarea.setUserType(CardDemoCommarea.USER_TYPE_USER);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);
        return session;
    }

    @Test
    void unauthenticatedRedirectsToSignonAndNonAdminGetsForbidden() throws Exception {
        mockMvc.perform(get("/ui/cousr00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cosgn00"));

        mockMvc.perform(get("/ui/cousr00").session(regularSession()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString(UserAdminMessages.MSG_ADMIN_REQUIRED)));
    }

    @Test
    void cousr00RendersListSupportsHtmxPagingAndLineSelection() throws Exception {
        MockHttpSession session = adminSession();

        // Full page GET
        mockMvc.perform(get("/ui/cousr00").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("List Users")))
                .andExpect(content().string(containsString("USER0001")))
                .andExpect(content().string(containsString("USER0010")));

        // HTMX PF8 forward returns fragment without <html> wrapper
        mockMvc.perform(post("/ui/cousr00")
                        .session(session)
                        .header("HX-Request", "true")
                        .param("action", "pf8"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<!DOCTYPE html>"))))
                .andExpect(content().string(containsString("USER0011")))
                .andExpect(content().string(containsString(UserAdminMessages.MSG_REACHED_BOTTOM)));

        // Line selection U -> redirect to /ui/cousr02
        mockMvc.perform(post("/ui/cousr00")
                        .session(session)
                        .param("action", "enter")
                        .param("sel", "", "U")
                        .param("rowUserId", "USER0011", "USER0012"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cousr02"));

        // Follow redirect to /ui/cousr02 -> auto-fetches USER0012
        when(repository.findById("USER0012"))
                .thenReturn(Optional.of(new UserSecurityEntity("USER0012", "First12", "Last12", "PASS12", "U")));
        mockMvc.perform(get("/ui/cousr02").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Update User")))
                .andExpect(content().string(containsString("First12")))
                .andExpect(content().string(containsString(UserAdminMessages.MSG_PRESS_PF5_TO_SAVE)));
    }

    @Test
    void cousr01AddScreenRendersAndValidates() throws Exception {
        MockHttpSession session = adminSession();

        mockMvc.perform(get("/ui/cousr01").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Add User")));

        mockMvc.perform(post("/ui/cousr01")
                        .session(session)
                        .param("action", "enter")
                        .param("firstName", "")
                        .param("lastName", "Smith")
                        .param("userId", "NEWUSR01")
                        .param("password", "PASS1234")
                        .param("userType", "U"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(UserAdminMessages.MSG_FIRST_NAME_EMPTY)));

        mockMvc.perform(post("/ui/cousr01")
                        .session(session)
                        .param("action", "pf3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/coadm01"));
    }

    @Test
    void cousr03DeleteScreenFetchesAndConfirmsDelete() throws Exception {
        MockHttpSession session = adminSession();
        UserSecurityEntity entity = new UserSecurityEntity("USER0004", "First4", "Last4", "PASS4", "U");
        when(repository.findById("USER0004")).thenReturn(Optional.of(entity));

        mockMvc.perform(get("/ui/cousr03").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Delete User")));

        mockMvc.perform(post("/ui/cousr03")
                        .session(session)
                        .param("action", "enter")
                        .param("userId", "USER0004"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("First4")))
                .andExpect(content().string(containsString(UserAdminMessages.MSG_PRESS_PF5_TO_DELETE)));

        mockMvc.perform(post("/ui/cousr03")
                        .session(session)
                        .param("action", "pf5")
                        .param("userId", "USER0004"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("User USER0004 has been deleted ...")));
    }
}
