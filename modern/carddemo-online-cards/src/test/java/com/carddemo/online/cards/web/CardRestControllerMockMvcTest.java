package com.carddemo.online.cards.web;

import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.online.cards.CardDemoOnlineCardsTestApplication;
import com.carddemo.online.cards.model.CardDetailDto;
import com.carddemo.online.cards.model.CardDetailRequest;
import com.carddemo.online.cards.model.CardListRequest;
import com.carddemo.online.cards.model.CardScreenConstants;
import com.carddemo.online.cards.model.CardUpdateRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = CardDemoOnlineCardsTestApplication.class,
        properties = "carddemo.online.cards.jpa-enabled=false")
@AutoConfigureMockMvc
class CardRestControllerMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CardRepository cardRepository;

    private CardEntity card1;
    private CardEntity card2;

    @BeforeEach
    void setUp() {
        card1 = new CardEntity("4000123456789012", 10000000001L, 123, "ALICE SMITH", "2028-07-31", "Y");
        card2 = new CardEntity("4000123456789013", 10000000001L, 456, "BOB JONES", "2029-05-15", "N");
    }

    @Test
    void getCardsReturnsPagedListAndRejectsInvalidFilter() throws Exception {
        when(cardRepository.findAll(any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(List.of(card1, card2), inv.getArgument(0), 2));

        mockMvc.perform(get("/api/cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(CardScreenConstants.MSG_LIST_INFORM_ACTIONS))
                .andExpect(jsonPath("$.fields.page.items", hasSize(2)))
                .andExpect(jsonPath("$.fields.page.items[0].cardNum").value("4000123456789012"));

        mockMvc.perform(get("/api/cards").param("acctId", "BAD"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(CardScreenConstants.MSG_ACCT_FILTER_INVALID));
    }

    @Test
    void postListWithSelectionTransitionsToDetailOrUpdate() throws Exception {
        when(cardRepository.findAll(any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(List.of(card1, card2), inv.getArgument(0), 2));

        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/api/cards").session(session))
                .andExpect(status().isOk());

        CardListRequest selectView = new CardListRequest(
                "", "", 1, CardScreenConstants.AID_ENTER,
                List.of("S", ""),
                List.of(card1.getCardNum(), card2.getCardNum()),
                List.of("10000000001", "10000000001"));

        mockMvc.perform(post("/api/cards/list")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(selectView)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value(CardScreenConstants.SCREEN_CARD_VIEW))
                .andExpect(jsonPath("$.fields.selectedCardNum").value("4000123456789012"));
    }

    @Test
    void getAndPostCardDetail() throws Exception {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(card1));
        when(cardRepository.findById("4999999999999999")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/cards/4000123456789012").param("acctId", "10000000001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.card.embossedName").value("ALICE SMITH"))
                .andExpect(jsonPath("$.fields.card.expiryMonth").value("07"))
                .andExpect(jsonPath("$.fields.card.expiryYear").value("2028"));

        mockMvc.perform(get("/api/cards/4999999999999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(CardScreenConstants.MSG_DID_NOT_FIND_ACCTCARD));

        CardDetailRequest detailReq = new CardDetailRequest("10000000001", "4000123456789012", "ENTER");
        mockMvc.perform(post("/api/cards/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(detailReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(CardScreenConstants.MSG_DETAIL_DISPLAYING));
    }

    @Test
    void putCardHandlesSuccessValidationErrorAndOptimisticConcurrencyConflict() throws Exception {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(card1));
        when(cardRepository.save(any(CardEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        // 409 Conflict when expectedOriginal does not match DB
        CardDetailDto staleOriginal = new CardDetailDto(
                "10000000001", "4000123456789012", 123,
                "STALE NAME", "07", "2028", "31", "2028-07-31", "Y");
        CardUpdateRequest conflictReq = new CardUpdateRequest(
                "10000000001", "4000123456789012",
                "ALICE NEW", "Y", "08", "2029", "31", "PF5", staleOriginal);

        mockMvc.perform(put("/api/cards/4000123456789012")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(conflictReq)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(CardScreenConstants.MSG_DATA_CHANGED_BEFORE_UPDATE));

        // 400 Bad Request on invalid active status
        CardUpdateRequest invalidReq = new CardUpdateRequest(
                "10000000001", "4000123456789012",
                "ALICE NEW", "Z", "08", "2029", "31", "PF5", null);
        mockMvc.perform(put("/api/cards/4000123456789012")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(CardScreenConstants.MSG_STATUS_MUST_BE_YES_NO));

        // 200 OK on valid update with matching expectedOriginal
        CardDetailDto matchingOriginal = CardDetailDto.fromEntity(card1);
        CardUpdateRequest validReq = new CardUpdateRequest(
                "10000000001", "4000123456789012",
                "ALICE NEW", "N", "10", "2030", "31", "PF5", matchingOriginal);
        mockMvc.perform(put("/api/cards/4000123456789012")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(CardScreenConstants.MSG_UPDATE_SUCCESS))
                .andExpect(jsonPath("$.fields.card.embossedName").value("ALICE NEW"))
                .andExpect(jsonPath("$.fields.card.activeStatus").value("N"));
    }

    @Test
    void postUpdateMultiStepSessionFlow() throws Exception {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(card1));
        when(cardRepository.save(any(CardEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        MockHttpSession session = new MockHttpSession();

        // Step 1: Fetch
        CardUpdateRequest fetchReq = new CardUpdateRequest(
                "10000000001", "4000123456789012", "", "", "", "", "", "ENTER", null);
        mockMvc.perform(post("/api/cards/update")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(fetchReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.updateState").value("SHOW_DETAILS"));

        // Step 2: Validate edits
        CardUpdateRequest editReq = new CardUpdateRequest(
                "10000000001", "4000123456789012", "ALICE UPDATED", "Y", "12", "2031", "31", "ENTER", null);
        mockMvc.perform(post("/api/cards/update")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(editReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.updateState").value("CHANGES_OK_NOT_CONFIRMED"));

        // Step 3: PF5 Save
        CardUpdateRequest saveReq = new CardUpdateRequest(
                "10000000001", "4000123456789012", "ALICE UPDATED", "Y", "12", "2031", "31", "PF5", null);
        mockMvc.perform(post("/api/cards/update")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(saveReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.updateState").value("CHANGES_OKAYED_AND_DONE"))
                .andExpect(jsonPath("$.message").value(CardScreenConstants.MSG_UPDATE_SUCCESS));
    }
}
