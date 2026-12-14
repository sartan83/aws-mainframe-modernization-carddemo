package com.carddemo.online.cards.web;

import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.online.cards.CardDemoOnlineCardsTestApplication;
import com.carddemo.online.cards.model.CardScreenConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = CardDemoOnlineCardsTestApplication.class,
        properties = "carddemo.online.cards.jpa-enabled=false")
@AutoConfigureMockMvc
class CardWebControllerMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CardRepository cardRepository;

    private CardEntity card1;

    @BeforeEach
    void setUp() {
        card1 = new CardEntity("4000123456789012", 10000000001L, 123, "ALICE SMITH", "2028-07-31", "Y");
    }

    @Test
    void cocrdliRendersListAndRedirectsOnViewAndUpdateSelection() throws Exception {
        when(cardRepository.findAll(any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(List.of(card1), inv.getArgument(0), 1));
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(card1));

        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(get("/ui/cocrdli").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("List Credit Cards")))
                .andExpect(content().string(containsString("4000123456789012")));

        // Select S with HTMX header -> redirect + HX-Redirect header to /ui/cocrdsl
        mockMvc.perform(post("/ui/cocrdli")
                        .session(session)
                        .header("HX-Request", "true")
                        .param("action", "ENTER")
                        .param("pageNumber", "1")
                        .param("rowSelection", "S")
                        .param("rowAcctId", "10000000001")
                        .param("rowCardNum", "4000123456789012"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cocrdsl"))
                .andExpect(header().string("HX-Redirect", "/ui/cocrdsl"));

        // Follow redirect to /ui/cocrdsl -> immediately displays selected card
        mockMvc.perform(get("/ui/cocrdsl").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("View Credit Card Detail")))
                .andExpect(content().string(containsString("ALICE SMITH")));
    }

    @Test
    void cocrdslManualSearchAndPf3Exit() throws Exception {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(card1));

        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(get("/ui/cocrdsl").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(CardScreenConstants.MSG_PROMPT_FOR_INPUT)));

        mockMvc.perform(post("/ui/cocrdsl")
                        .session(session)
                        .param("acctId", "10000000001")
                        .param("cardNum", "4000123456789012")
                        .param("action", "ENTER"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("ALICE SMITH")))
                .andExpect(content().string(containsString(CardScreenConstants.MSG_DETAIL_DISPLAYING)));

        mockMvc.perform(post("/ui/cocrdsl")
                        .session(session)
                        .param("action", "PF3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/comen01"));
    }

    @Test
    void cocrdupFullWebFormUpdateFlow() throws Exception {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(card1));
        when(cardRepository.save(any(CardEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        MockHttpSession session = new MockHttpSession();

        // Direct open with query params
        mockMvc.perform(get("/ui/cocrdup")
                        .session(session)
                        .param("acctId", "10000000001")
                        .param("cardNum", "4000123456789012"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Update Credit Card Details")))
                .andExpect(content().string(containsString("ALICE SMITH")));

        // Submit edits -> confirmation prompt with F5=Save button
        mockMvc.perform(post("/ui/cocrdup")
                        .session(session)
                        .param("acctId", "10000000001")
                        .param("cardNum", "4000123456789012")
                        .param("embossedName", "ALICE UPDATED")
                        .param("activeStatus", "N")
                        .param("expiryMonth", "11")
                        .param("expiryYear", "2030")
                        .param("expiryDay", "31")
                        .param("action", "ENTER"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(CardScreenConstants.MSG_UPDATE_PROMPT_CONFIRM)))
                .andExpect(content().string(containsString("F5=Save")));

        // PF5 -> saves to DB
        mockMvc.perform(post("/ui/cocrdup")
                        .session(session)
                        .param("acctId", "10000000001")
                        .param("cardNum", "4000123456789012")
                        .param("embossedName", "ALICE UPDATED")
                        .param("activeStatus", "N")
                        .param("expiryMonth", "11")
                        .param("expiryYear", "2030")
                        .param("expiryDay", "31")
                        .param("action", "PF5"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(CardScreenConstants.MSG_UPDATE_SUCCESS)));
    }
}
