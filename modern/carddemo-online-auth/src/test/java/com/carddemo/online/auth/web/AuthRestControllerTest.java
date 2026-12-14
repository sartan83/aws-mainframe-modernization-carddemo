package com.carddemo.online.auth.web;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.auth.OnlineAuthTestApplication;
import com.carddemo.online.auth.service.SignonService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AuthRestController.class)
@ContextConfiguration(classes = OnlineAuthTestApplication.class)
@Import({SignonService.class, AuthRestControllerTest.ClockConfig.class})
class AuthRestControllerTest {

    @TestConfiguration
    static class ClockConfig {
        @Bean
        CardDemoClock cardDemoClock() {
            return CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 10, 15, 20), ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserSecurityRepository userSecurityRepository;

    @Test
    void getSignonReturnsHeaderAndInitialState() throws Exception {
        mockMvc.perform(get("/api/auth/signon"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value(CardDemoConstants.PGM_SIGNON))
                .andExpect(jsonPath("$.fields.header.tranId").value("CC00"))
                .andExpect(jsonPath("$.fields.header.programName").value("COSGN00C"))
                .andExpect(jsonPath("$.fields.header.currentDate").value("12/14/26"))
                .andExpect(jsonPath("$.fields.header.currentTime").value("10:15:20"));
    }

    @Test
    void signonRegularUserRoutesToMainMenuAndPopulatesSessionCommarea() throws Exception {
        when(userSecurityRepository.findById("USER0001"))
                .thenReturn(Optional.of(new UserSecurityEntity("USER0001", "Jane", "Doe", "PASSWORD", "U")));

        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(post("/api/auth/signon")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"user0001","password":"password"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COMEN01C"))
                .andExpect(jsonPath("$.fields.targetUrl").value("/ui/comen01"))
                .andExpect(jsonPath("$.commarea.userId").value("USER0001"))
                .andExpect(jsonPath("$.commarea.userType").value("U"));

        CardDemoCommarea saved = (CardDemoCommarea) session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        assertThat(saved).isNotNull();
        assertThat(saved.isAuthenticated()).isTrue();
        assertThat(saved.isRegularUser()).isTrue();
        assertThat(saved.getToProgram()).isEqualTo("COMEN01C");
    }

    @Test
    void signonAdminUserRoutesToAdminMenu() throws Exception {
        when(userSecurityRepository.findById("ADMIN001"))
                .thenReturn(Optional.of(new UserSecurityEntity("ADMIN001", "Root", "Admin", "PASSWORD", "A")));

        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(post("/api/auth/signon")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"ADMIN001","password":"PASSWORD"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COADM01C"))
                .andExpect(jsonPath("$.fields.targetUrl").value("/ui/coadm01"))
                .andExpect(jsonPath("$.commarea.userType").value("A"));

        CardDemoCommarea saved = (CardDemoCommarea) session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        assertThat(saved).isNotNull();
        assertThat(saved.isAdmin()).isTrue();
    }

    @Test
    void signonMissingUserIdReturns400WithExactCobolMessage() throws Exception {
        mockMvc.perform(post("/api/auth/signon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"","password":"PASSWORD"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.nextScreen").value("COSGN00C"))
                .andExpect(jsonPath("$.message").value("Please enter User ID ..."));
    }

    @Test
    void signonMissingPasswordReturns400WithExactCobolMessage() throws Exception {
        mockMvc.perform(post("/api/auth/signon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"USER0001","password":""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.nextScreen").value("COSGN00C"))
                .andExpect(jsonPath("$.message").value("Please enter Password ..."));
    }

    @Test
    void signonWrongPasswordReturns401WithExactCobolMessage() throws Exception {
        when(userSecurityRepository.findById("USER0001"))
                .thenReturn(Optional.of(new UserSecurityEntity("USER0001", "Jane", "Doe", "PASSWORD", "U")));

        mockMvc.perform(post("/api/auth/signon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"USER0001","password":"BADPASS"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Wrong Password. Try again ..."));
    }

    @Test
    void signonUserNotFoundReturns401WithExactCobolMessage() throws Exception {
        when(userSecurityRepository.findById("GHOST001")).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/auth/signon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"GHOST001","password":"PASSWORD"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("User not found. Try again ..."));
    }

    @Test
    void signoffClearsSessionCommareaAndReturnsThankYou() throws Exception {
        MockHttpSession session = new MockHttpSession();
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId("USER0001");
        commarea.setUserType("U");
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);

        mockMvc.perform(post("/api/auth/signoff").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COSGN00C"))
                .andExpect(jsonPath("$.message").value(CardDemoMessages.MSG_THANK_YOU))
                .andExpect(jsonPath("$.commarea.authenticated").value(false));

        CardDemoCommarea after = (CardDemoCommarea) session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        assertThat(after.isAuthenticated()).isFalse();
    }

    @Test
    void signonInvalidActionKeyReturns400WithInvalidKeyMessage() throws Exception {
        mockMvc.perform(post("/api/auth/signon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId":"USER0001","password":"PASSWORD","action":"PF9"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(CardDemoMessages.MSG_INVALID_KEY));
    }
}
