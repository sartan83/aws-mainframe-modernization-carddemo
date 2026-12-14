package com.carddemo.online.auth.web;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.online.auth.OnlineAuthTestApplication;
import com.carddemo.online.auth.service.AdminMenuService;
import com.carddemo.online.auth.service.MainMenuService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = MenuRestController.class)
@ContextConfiguration(classes = OnlineAuthTestApplication.class)
@Import({MainMenuService.class, AdminMenuService.class, MenuRestControllerTest.ClockConfig.class})
class MenuRestControllerTest {

    @TestConfiguration
    static class ClockConfig {
        @Bean
        CardDemoClock cardDemoClock() {
            return CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 10, 15, 20), ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    private MockHttpSession sessionFor(String userId, String userType) {
        MockHttpSession session = new MockHttpSession();
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId(userId);
        commarea.setUserType(userType);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);
        return session;
    }

    @Test
    void getMainMenuUnauthenticatedReturns401() throws Exception {
        mockMvc.perform(get("/api/menu/main"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.nextScreen").value("COSGN00C"));
    }

    @Test
    void getMainMenuAuthenticatedReturnsAllElevenOptions() throws Exception {
        MockHttpSession session = sessionFor("USER0001", "U");

        mockMvc.perform(get("/api/menu/main").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COMEN01C"))
                .andExpect(jsonPath("$.fields.optionCount").value(11))
                .andExpect(jsonPath("$.fields.options.length()").value(11))
                .andExpect(jsonPath("$.fields.options[0].programName").value("COACTVWC"))
                .andExpect(jsonPath("$.fields.options[10].programName").value("COPAUS0C"));
    }

    @Test
    void postMainMenuValidOptionDispatchesAndUpdatesCommarea() throws Exception {
        MockHttpSession session = sessionFor("USER0001", "U");

        mockMvc.perform(post("/api/menu/main")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"option":"03"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COCRDLIC"))
                .andExpect(jsonPath("$.fields.targetUrl").value("/ui/cocrdli"))
                .andExpect(jsonPath("$.commarea.fromProgram").value("COMEN01C"))
                .andExpect(jsonPath("$.commarea.toProgram").value("COCRDLIC"));
    }

    @Test
    void postMainMenuInvalidOptionReturns400() throws Exception {
        MockHttpSession session = sessionFor("USER0001", "U");

        mockMvc.perform(post("/api/menu/main")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"option":"99"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.nextScreen").value("COMEN01C"))
                .andExpect(jsonPath("$.message").value("Please enter a valid option number..."));
    }

    @Test
    void postMainMenuPf3SignsOffSession() throws Exception {
        MockHttpSession session = sessionFor("USER0001", "U");

        mockMvc.perform(post("/api/menu/main")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action":"PF3"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COSGN00C"))
                .andExpect(jsonPath("$.message").value(CardDemoMessages.MSG_THANK_YOU));

        CardDemoCommarea after = (CardDemoCommarea) session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        assertThat(after.isAuthenticated()).isFalse();
    }

    @Test
    void getAdminMenuRejectsRegularUserWith403() throws Exception {
        MockHttpSession session = sessionFor("USER0001", "U");

        mockMvc.perform(get("/api/menu/admin").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.nextScreen").value("COMEN01C"))
                .andExpect(jsonPath("$.message").value("No access - Admin Only option..."));
    }

    @Test
    void getAdminMenuAuthenticatedAdminReturnsSixOptions() throws Exception {
        MockHttpSession session = sessionFor("ADMIN001", "A");

        mockMvc.perform(get("/api/menu/admin").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COADM01C"))
                .andExpect(jsonPath("$.fields.optionCount").value(6))
                .andExpect(jsonPath("$.fields.options.length()").value(6))
                .andExpect(jsonPath("$.fields.options[0].programName").value("COUSR00C"))
                .andExpect(jsonPath("$.fields.options[5].programName").value("COTRTUPC"));
    }

    @Test
    void postAdminMenuValidOptionDispatchesAndInvalidReturns400() throws Exception {
        MockHttpSession session = sessionFor("ADMIN001", "A");

        mockMvc.perform(post("/api/menu/admin")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"option":"2"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COUSR01C"))
                .andExpect(jsonPath("$.fields.targetUrl").value("/ui/cousr01"));

        mockMvc.perform(post("/api/menu/admin")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"option":"7"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Please enter a valid option number..."));
    }

    @Test
    void postAdminMenuPf3SignsOffSession() throws Exception {
        MockHttpSession session = sessionFor("ADMIN001", "A");

        mockMvc.perform(post("/api/menu/admin")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"action":"PF3"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COSGN00C"));

        CardDemoCommarea after = (CardDemoCommarea) session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        assertThat(after.isAuthenticated()).isFalse();
    }
}
