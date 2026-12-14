package com.carddemo.online.cards.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.online.cards.model.CardDetailDto;
import com.carddemo.online.cards.model.CardDetailRequest;
import com.carddemo.online.cards.model.CardScreenConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CardDetailServiceTest {

    @Mock
    private CardRepository cardRepository;

    private CardDetailService service;
    private CardEntity sampleCard;

    @BeforeEach
    void setUp() {
        CardDemoClock clock = CardDemoClock.fixed(
                LocalDateTime.of(2026, 12, 14, 10, 30, 0), ZoneId.of("UTC"));
        service = new CardDetailService(cardRepository, clock);
        sampleCard = new CardEntity(
                "4000123456789012", 10000000001L, 321, "ALICE SMITH", "2028-07-31", "Y");
    }

    @Test
    void openScreenFromCardListImmediatelyLoadsCard() {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(sampleCard));

        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
        commarea.setAcctId("10000000001");
        commarea.setCardNum("4000123456789012");

        ScreenResponse resp = service.openScreen(commarea);
        assertFalse(resp.hasErrors());
        assertEquals(CardScreenConstants.MSG_DETAIL_DISPLAYING, resp.getMessage());
        CardDetailDto dto = (CardDetailDto) resp.getFields().get("card");
        assertEquals("ALICE SMITH", dto.embossedName());
        assertEquals("07", dto.expiryMonth());
        assertEquals("2028", dto.expiryYear());
        assertEquals("Y", dto.activeStatus());
    }

    @Test
    void openScreenFreshPromptsForKeys() {
        ScreenResponse resp = service.openScreen(new CardDemoCommarea());
        assertFalse(resp.hasErrors());
        assertEquals(CardScreenConstants.MSG_PROMPT_FOR_INPUT, resp.getMessage());
    }

    @Test
    void validatesMissingAndMalformedKeys() {
        ScreenResponse bothBlank = service.process(
                new CardDetailRequest("", "", CardScreenConstants.AID_ENTER), new CardDemoCommarea());
        assertTrue(bothBlank.hasErrors());
        assertEquals(CardScreenConstants.MSG_NO_INPUT_RECEIVED, bothBlank.getMessage());

        ScreenResponse missingAcct = service.process(
                new CardDetailRequest("", "4000123456789012", CardScreenConstants.AID_ENTER), new CardDemoCommarea());
        assertTrue(missingAcct.hasErrors());
        assertEquals(CardScreenConstants.MSG_ACCT_NOT_PROVIDED, missingAcct.getMessage());

        ScreenResponse missingCard = service.process(
                new CardDetailRequest("10000000001", "", CardScreenConstants.AID_ENTER), new CardDemoCommarea());
        assertTrue(missingCard.hasErrors());
        assertEquals(CardScreenConstants.MSG_CARD_NOT_PROVIDED, missingCard.getMessage());

        ScreenResponse badCard = service.process(
                new CardDetailRequest("10000000001", "4000ABC", CardScreenConstants.AID_ENTER), new CardDemoCommarea());
        assertTrue(badCard.hasErrors());
        assertEquals(CardScreenConstants.MSG_CARD_FILTER_INVALID, badCard.getMessage());
    }

    @Test
    void returnsNotFoundOnMissingCardOrAccountMismatch() {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(sampleCard));
        when(cardRepository.findById("4000999999999999")).thenReturn(Optional.empty());

        ScreenResponse mismatch = service.process(
                new CardDetailRequest("10000000099", "4000123456789012", CardScreenConstants.AID_ENTER),
                new CardDemoCommarea());
        assertTrue(mismatch.hasErrors());
        assertEquals(CardScreenConstants.MSG_DID_NOT_FIND_ACCTCARD, mismatch.getMessage());

        ScreenResponse notFound = service.process(
                new CardDetailRequest("10000000001", "4000999999999999", CardScreenConstants.AID_ENTER),
                new CardDemoCommarea());
        assertTrue(notFound.hasErrors());
        assertEquals(CardScreenConstants.MSG_DID_NOT_FIND_ACCTCARD, notFound.getMessage());
    }

    @Test
    void pf3ReturnsToCallerOrMainMenu() {
        CardDemoCommarea fromList = new CardDemoCommarea();
        fromList.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
        ScreenResponse toList = service.process(
                new CardDetailRequest("", "", CardScreenConstants.AID_PF3), fromList);
        assertEquals(CardScreenConstants.SCREEN_CARD_LIST, toList.getNextScreen());
        assertEquals(CardScreenConstants.PGM_CARD_LIST, toList.getCommarea().getToProgram());

        ScreenResponse toMenu = service.process(
                new CardDetailRequest("", "", CardScreenConstants.AID_PF3), new CardDemoCommarea());
        assertEquals(CardScreenConstants.SCREEN_MAIN_MENU, toMenu.getNextScreen());
        assertEquals(CardDemoConstants.PGM_MAIN_MENU, toMenu.getCommarea().getToProgram());
    }
}
