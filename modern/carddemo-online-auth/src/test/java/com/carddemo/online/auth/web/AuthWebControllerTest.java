package com.carddemo.online.auth.web;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.data.entity.UserSecurityEntity;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.online.auth.OnlineAuthTestApplication;
import com.carddemo.online.auth.service.AdminMenuService;
import com.carddemo.online.auth.service.MainMenuService;
import com.carddemo.online.auth.service.SignonService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(controllers = AuthWebController.class)
@ContextConfiguration(classes = OnlineAuthTestApplication.class)
@Import({SignonService.class, MainMenuService.class, AdminMenuService.class, AuthWebControllerTest.ClockConfig.class})
class AuthWebControllerTest {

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

    private MockHttpSession sessionFor(String userId, String userType) {
        MockHttpSession session = new MockHttpSession();
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId(userId);
        commarea.setUserType(userType);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);
        return session;
    }

    @Test
    void rootRedirectsToSignon() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cosgn00"));
    }

    @Test
    void getSignonRendersBmsTemplate() throws Exception {
        mockMvc.perform(get("/ui/cosgn00"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/cosgn00"))
                .andExpect(content().string(containsString("COSGN00C")))
                .andExpect(content().string(containsString("NATIONAL RESERVE NOTE")))
                .andExpect(content().string(containsString("ENTER=Sign-on  F3=Exit")));
    }

    @Test
    void postSignonRoutesRegularUserToMainMenuAndAdminToAdminMenu() throws Exception {
        when(userSecurityRepository.findById("USER0001"))
                .thenReturn(Optional.of(new UserSecurityEntity("USER0001", "Jane", "Doe", "PASSWORD", "U")));
        when(userSecurityRepository.findById("ADMIN001"))
                .thenReturn(Optional.of(new UserSecurityEntity("ADMIN001", "Root", "Admin", "PASSWORD", "A")));

        mockMvc.perform(post("/ui/cosgn00")
                        .param("userId", "user0001")
                        .param("password", "password"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/comen01"));

        mockMvc.perform(post("/ui/cosgn00")
                        .param("userId", "admin001")
                        .param("password", "password"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/coadm01"));
    }

    @Test
    void postSignonInvalidCredentialsRendersExactErrorMessage() throws Exception {
        when(userSecurityRepository.findById("USER0001"))
                .thenReturn(Optional.of(new UserSecurityEntity("USER0001", "Jane", "Doe", "PASSWORD", "U")));

        mockMvc.perform(post("/ui/cosgn00")
                        .param("userId", "USER0001")
                        .param("password", "WRONG"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/cosgn00"))
                .andExpect(content().string(containsString("Wrong Password. Try again ...")));
    }

    @Test
    void getMainMenuUnauthenticatedRedirectsToSignon() throws Exception {
        mockMvc.perform(get("/ui/comen01"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cosgn00"));
    }

    @Test
    void getAndPostMainMenuRendersOptionsDispatchesAndHandlesErrors() throws Exception {
        MockHttpSession session = sessionFor("USER0001", "U");

        mockMvc.perform(get("/ui/comen01").session(session))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/comen01"))
                .andExpect(content().string(containsString("Main Menu")))
                .andExpect(content().string(containsString("01. Account View")))
                .andExpect(content().string(containsString("11. Pending Authorization View")));

        mockMvc.perform(post("/ui/comen01").session(session).param("option", "10"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cobil00"));

        mockMvc.perform(post("/ui/comen01").session(session).param("option", "99"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/comen01"))
                .andExpect(content().string(containsString("Please enter a valid option number...")));
    }

    @Test
    void postMainMenuPf3RedirectsToSignonWithThankYouFlashAndClearsSession() throws Exception {
        MockHttpSession session = sessionFor("USER0001", "U");

        mockMvc.perform(post("/ui/comen01").session(session).param("action", "PF3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cosgn00"))
                .andExpect(flash().attribute("message", CardDemoMessages.MSG_THANK_YOU));

        CardDemoCommarea after = (CardDemoCommarea) session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        assertThat(after.isAuthenticated()).isFalse();
    }

    @Test
    void getAdminMenuRedirectsRegularUserToMainMenuAndAllowsAdmin() throws Exception {
        MockHttpSession regularSession = sessionFor("USER0001", "U");
        mockMvc.perform(get("/ui/coadm01").session(regularSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/comen01"));

        MockHttpSession adminSession = sessionFor("ADMIN001", "A");
        mockMvc.perform(get("/ui/coadm01").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/coadm01"))
                .andExpect(content().string(containsString("Admin Menu")))
                .andExpect(content().string(containsString("01. User List (Security)")))
                .andExpect(content().string(containsString("06. Transaction Type Maintenance (Db2)")));

        mockMvc.perform(post("/ui/coadm01").session(adminSession).param("option", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cousr00"));
    }
}
