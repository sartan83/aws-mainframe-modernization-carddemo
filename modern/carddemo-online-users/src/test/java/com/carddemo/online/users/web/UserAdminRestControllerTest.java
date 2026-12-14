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
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = TestUsersApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("users-unit-test")
class UserAdminRestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserSecurityRepository repository;

    private List<UserSecurityEntity> dataset;

    @BeforeEach
    void setUp() {
        dataset = new ArrayList<>();
        for (int i = 1; i <= 15; i++) {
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

    private MockHttpSession regularUserSession() {
        MockHttpSession session = new MockHttpSession();
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId("USER0002");
        commarea.setUserType(CardDemoCommarea.USER_TYPE_USER);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);
        return session;
    }

    @Test
    void unauthenticatedAndNonAdminRequestsAreRejected() throws Exception {
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.nextScreen").value("COSGN00C"));

        mockMvc.perform(get("/api/users").session(regularUserSession()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(UserAdminMessages.MSG_ADMIN_REQUIRED));
    }

    @Test
    void listAndPagingFlowWorksAcrossSession() throws Exception {
        MockHttpSession session = adminSession();

        mockMvc.perform(get("/api/users").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.paging.pageNumber").value(1))
                .andExpect(jsonPath("$.fields.paging.items.length()").value(10))
                .andExpect(jsonPath("$.fields.paging.hasNext").value(true));

        mockMvc.perform(get("/api/users").param("direction", "next").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.paging.pageNumber").value(2))
                .andExpect(jsonPath("$.fields.paging.items.length()").value(5))
                .andExpect(jsonPath("$.message").value(UserAdminMessages.MSG_REACHED_BOTTOM));

        mockMvc.perform(get("/api/users").param("direction", "prev").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.paging.pageNumber").value(1))
                .andExpect(jsonPath("$.message").value(UserAdminMessages.MSG_REACHED_TOP));
    }

    @Test
    void lineSelectionSupportsUpdateDeleteAndRejectsInvalid() throws Exception {
        MockHttpSession session = adminSession();
        mockMvc.perform(get("/api/users").session(session)).andExpect(status().isOk());

        mockMvc.perform(post("/api/users/select")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectionCode\":\"U\",\"selectedUserId\":\"USER0003\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value(UserAdminMessages.PGM_USER_UPDATE));

        mockMvc.perform(post("/api/users/select")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectionCode\":\"X\",\"selectedUserId\":\"USER0003\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(UserAdminMessages.MSG_INVALID_SELECTION));
    }

    @Test
    void addUpdateAndDeleteEndpointsEnforceCobolRules() throws Exception {
        MockHttpSession session = adminSession();

        when(repository.existsById("NEW00001")).thenReturn(false);
        mockMvc.perform(post("/api/users")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"NEW00001\",\"firstName\":\"Eva\",\"lastName\":\"Lee\",\"password\":\"PASS1234\",\"userType\":\"U\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("User NEW00001 has been added ..."));

        when(repository.existsById("USER0001")).thenReturn(true);
        mockMvc.perform(post("/api/users")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"USER0001\",\"firstName\":\"Eva\",\"lastName\":\"Lee\",\"password\":\"PASS1234\",\"userType\":\"U\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(UserAdminMessages.MSG_USER_ALREADY_EXISTS));

        UserSecurityEntity existing = new UserSecurityEntity("USER0002", "First2", "Last2", "PASS2", "U");
        when(repository.findById("USER0002")).thenReturn(Optional.of(existing));

        mockMvc.perform(get("/api/users/USER0002").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.user.firstName").value("First2"));

        // Unchanged update -> 400 Please modify to update ...
        mockMvc.perform(put("/api/users/USER0002")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"First2\",\"lastName\":\"Last2\",\"password\":\"PASS2\",\"userType\":\"U\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(UserAdminMessages.MSG_PLEASE_MODIFY));

        // Modified update -> 200
        mockMvc.perform(put("/api/users/USER0002")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Updated2\",\"lastName\":\"Last2\",\"password\":\"PASS2\",\"userType\":\"A\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("User USER0002 has been updated ..."));

        // Delete -> 200
        mockMvc.perform(delete("/api/users/USER0002").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("User USER0002 has been deleted ..."));

        // Delete missing -> 404
        when(repository.findById("MISSING1")).thenReturn(Optional.empty());
        mockMvc.perform(delete("/api/users/MISSING1").session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(UserAdminMessages.MSG_USER_NOT_FOUND));
    }
}
