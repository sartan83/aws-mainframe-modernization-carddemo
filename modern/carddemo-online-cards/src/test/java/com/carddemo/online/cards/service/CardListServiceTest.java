package com.carddemo.online.cards.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.PagingResult;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.online.cards.model.CardListRequest;
import com.carddemo.online.cards.model.CardScreenConstants;
import com.carddemo.online.cards.model.CardSummaryDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CardListServiceTest {

    @Mock
    private CardRepository cardRepository;

    private CardListService service;
    private List<CardEntity> sampleCards;

    @BeforeEach
    void setUp() {
        CardDemoClock clock = CardDemoClock.fixed(
                LocalDateTime.of(2026, 12, 14, 10, 30, 0), ZoneId.of("UTC"));
        service = new CardListService(cardRepository, clock);
        sampleCards = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            String cardNum = String.format("40000000000000%02d", i);
            long acctId = (i <= 5) ? 10000000001L : 10000000002L;
            sampleCards.add(new CardEntity(cardNum, acctId, 100 + i, "USER " + i, "2028-12-31", "Y"));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void pagingForwardAndBackwardWithBoundaryMessages() {
        when(cardRepository.findAll(any(Pageable.class))).thenAnswer(inv -> {
            Pageable p = inv.getArgument(0);
            int start = (int) p.getOffset();
            int end = Math.min(start + p.getPageSize(), sampleCards.size());
            List<CardEntity> slice = start >= sampleCards.size() ? List.of() : sampleCards.subList(start, end);
            return new PageImpl<>(slice, p, sampleCards.size());
        });

        CardDemoCommarea commarea = new CardDemoCommarea();

        // Page 1 (7 rows)
        ScreenResponse p1 = service.openScreen(commarea);
        assertFalse(p1.hasErrors());
        assertEquals(CardScreenConstants.MSG_LIST_INFORM_ACTIONS, p1.getMessage());
        PagingResult<CardSummaryDto> page1 = (PagingResult<CardSummaryDto>) p1.getFields().get("page");
        assertEquals(7, page1.items().size());
        assertEquals(1, page1.pageNumber());
        assertTrue(page1.hasNext());
        assertFalse(page1.hasPrevious());

        // PF7 on Page 1 -> NO PREVIOUS PAGES TO DISPLAY
        ScreenResponse pf7OnFirst = service.process(
                new CardListRequest("", "", 1, CardScreenConstants.AID_PF7, List.of(), List.of(), List.of()),
                p1.getCommarea());
        assertTrue(pf7OnFirst.hasErrors());
        assertEquals(CardScreenConstants.MSG_LIST_NO_PREV_PAGES, pf7OnFirst.getMessage());
        assertEquals(1, pf7OnFirst.getFields().get("pageNumber"));

        // PF8 -> Page 2 (remaining 3 rows)
        ScreenResponse p2 = service.process(
                new CardListRequest("", "", 1, CardScreenConstants.AID_PF8, List.of(), List.of(), List.of()),
                p1.getCommarea());
        assertFalse(p2.hasErrors());
        PagingResult<CardSummaryDto> page2 = (PagingResult<CardSummaryDto>) p2.getFields().get("page");
        assertEquals(3, page2.items().size());
        assertEquals(2, page2.pageNumber());
        assertFalse(page2.hasNext());
        assertTrue(page2.hasPrevious());

        // PF8 on Page 2 (last page) -> NO MORE PAGES TO DISPLAY
        ScreenResponse pf8OnLast = service.process(
                new CardListRequest("", "", 2, CardScreenConstants.AID_PF8, List.of(), List.of(), List.of()),
                p2.getCommarea());
        assertTrue(pf8OnLast.hasErrors());
        assertEquals(CardScreenConstants.MSG_LIST_NO_MORE_PAGES, pf8OnLast.getMessage());
        assertEquals(2, pf8OnLast.getFields().get("pageNumber"));

        // PF7 on Page 2 -> back to Page 1
        ScreenResponse backToP1 = service.process(
                new CardListRequest("", "", 2, CardScreenConstants.AID_PF7, List.of(), List.of(), List.of()),
                pf8OnLast.getCommarea());
        assertFalse(backToP1.hasErrors());
        assertEquals(1, backToP1.getFields().get("pageNumber"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void filtersByAccountIdAndCardNumber() {
        List<CardEntity> acct1Cards = sampleCards.subList(0, 5);
        when(cardRepository.findByAcctId(eq(10000000001L), any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(acct1Cards, inv.getArgument(1), acct1Cards.size()));

        ScreenResponse byAcct = service.process(
                CardListRequest.filter("10000000001", "", 1), new CardDemoCommarea());
        assertFalse(byAcct.hasErrors());
        PagingResult<CardSummaryDto> page = (PagingResult<CardSummaryDto>) byAcct.getFields().get("page");
        assertEquals(5, page.items().size());

        when(cardRepository.findById("4000000000000003"))
                .thenReturn(Optional.of(sampleCards.get(2)));
        ScreenResponse byCard = service.process(
                CardListRequest.filter("", "4000000000000003", 1), new CardDemoCommarea());
        assertFalse(byCard.hasErrors());
        PagingResult<CardSummaryDto> cardPage = (PagingResult<CardSummaryDto>) byCard.getFields().get("page");
        assertEquals(1, cardPage.items().size());
        assertEquals("4000000000000003", cardPage.items().get(0).cardNum());

        when(cardRepository.findById("4999999999999999")).thenReturn(Optional.empty());
        ScreenResponse notFound = service.process(
                CardListRequest.filter("", "4999999999999999", 1), new CardDemoCommarea());
        assertTrue(notFound.hasErrors());
        assertEquals(CardScreenConstants.MSG_LIST_NO_RECORDS_FOUND, notFound.getMessage());
    }

    @Test
    void rejectsInvalidAccountAndCardFilters() {
        ScreenResponse badAcct = service.process(
                CardListRequest.filter("ABC", "", 1), new CardDemoCommarea());
        assertTrue(badAcct.hasErrors());
        assertEquals(CardScreenConstants.MSG_ACCT_FILTER_INVALID, badAcct.getMessage());
        assertEquals(true, badAcct.getFields().get("protectSelectRows"));

        ScreenResponse badCard = service.process(
                CardListRequest.filter("", "1234", 1), new CardDemoCommarea());
        assertTrue(badCard.hasErrors());
        assertEquals(CardScreenConstants.MSG_CARD_FILTER_INVALID, badCard.getMessage());
    }

    @Test
    void handlesLineSelectionsViewUpdateMultipleAndInvalid() {
        when(cardRepository.findAll(any(Pageable.class)))
                .thenAnswer(inv -> new PageImpl<>(sampleCards.subList(0, 7), inv.getArgument(0), sampleCards.size()));

        CardDemoCommarea commarea = service.openScreen(new CardDemoCommarea()).getCommarea();

        // S on row 1 -> transition to COCRDSLC
        ScreenResponse viewResp = service.process(
                new CardListRequest("", "", 1, CardScreenConstants.AID_ENTER,
                        List.of("S", "", "", "", "", "", ""),
                        List.of("4000000000000001"),
                        List.of("10000000001")),
                commarea.copy());
        assertFalse(viewResp.hasErrors());
        assertEquals(CardScreenConstants.SCREEN_CARD_VIEW, viewResp.getNextScreen());
        assertEquals("COCRDSLC", viewResp.getCommarea().getToProgram());
        assertEquals("4000000000000001", viewResp.getCommarea().getCardNum());
        assertEquals("10000000001", viewResp.getCommarea().getAcctId());

        // U on row 2 -> transition to COCRDUPC
        ScreenResponse updateResp = service.process(
                new CardListRequest("", "", 1, CardScreenConstants.AID_ENTER,
                        List.of("", "U", "", "", "", "", ""),
                        List.of("4000000000000001", "4000000000000002"),
                        List.of("10000000001", "10000000001")),
                commarea.copy());
        assertFalse(updateResp.hasErrors());
        assertEquals(CardScreenConstants.SCREEN_CARD_UPDATE, updateResp.getNextScreen());
        assertEquals("COCRDUPC", updateResp.getCommarea().getToProgram());
        assertEquals("4000000000000002", updateResp.getCommarea().getCardNum());

        // Multiple selections -> error
        ScreenResponse multiResp = service.process(
                new CardListRequest("", "", 1, CardScreenConstants.AID_ENTER,
                        List.of("S", "U", "", "", "", "", ""),
                        List.of("4000000000000001", "4000000000000002"),
                        List.of("10000000001", "10000000001")),
                commarea.copy());
        assertTrue(multiResp.hasErrors());
        assertEquals(CardScreenConstants.MSG_LIST_MORE_THAN_ONE_ACTION, multiResp.getMessage());

        // Invalid code -> error
        ScreenResponse invalidResp = service.process(
                new CardListRequest("", "", 1, CardScreenConstants.AID_ENTER,
                        List.of("X", "", "", "", "", "", ""),
                        List.of("4000000000000001"),
                        List.of("10000000001")),
                commarea.copy());
        assertTrue(invalidResp.hasErrors());
        assertEquals(CardScreenConstants.MSG_LIST_INVALID_ACTION_CODE, invalidResp.getMessage());
    }

    @Test
    void pf3ExitsToMainMenu() {
        ScreenResponse resp = service.process(
                new CardListRequest("", "", 1, CardScreenConstants.AID_PF3, List.of(), List.of(), List.of()),
                new CardDemoCommarea());
        assertEquals(CardScreenConstants.SCREEN_MAIN_MENU, resp.getNextScreen());
        assertEquals(CardDemoConstants.PGM_MAIN_MENU, resp.getCommarea().getToProgram());
        assertEquals(CardScreenConstants.MSG_LIST_EXIT, resp.getMessage());
        assertEquals(MessageSeverity.INFO, resp.getMessageSeverity());
    }
}
