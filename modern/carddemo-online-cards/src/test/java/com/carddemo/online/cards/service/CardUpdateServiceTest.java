package com.carddemo.online.cards.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.online.cards.model.CardDetailDto;
import com.carddemo.online.cards.model.CardScreenConstants;
import com.carddemo.online.cards.model.CardUpdateRequest;
import com.carddemo.online.cards.model.CardUpdateState;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CardUpdateServiceTest {

    @Mock
    private CardRepository cardRepository;

    private CardUpdateService service;
    private CardEntity sampleCard;

    @BeforeEach
    void setUp() {
        CardDemoClock clock = CardDemoClock.fixed(
                LocalDateTime.of(2026, 12, 14, 10, 30, 0), ZoneId.of("UTC"));
        service = new CardUpdateService(cardRepository, clock);
        sampleCard = new CardEntity(
                "4000123456789012", 10000000001L, 321, "ALICE SMITH", "2028-07-31", "Y");
    }

    @Test
    void fullHappyPathFetchValidateConfirmAndSave() {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(sampleCard));
        when(cardRepository.save(any(CardEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        // Step 1: Open from COCRDLIC
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
        commarea.setAcctId("10000000001");
        commarea.setCardNum("4000123456789012");

        ScreenResponse fetched = service.openScreen(commarea);
        assertFalse(fetched.hasErrors());
        assertEquals(CardUpdateState.SHOW_DETAILS.name(), fetched.getFields().get("updateState"));
        assertEquals(CardScreenConstants.MSG_UPDATE_DETAILS_SHOWN, fetched.getMessage());

        // Step 2: Submit valid edits -> awaits PF5 confirmation
        ScreenResponse validated = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "ALICE JOHNSON", "N", "11", "2030", "31", CardScreenConstants.AID_ENTER, null),
                fetched.getCommarea());
        assertFalse(validated.hasErrors());
        assertEquals(CardUpdateState.CHANGES_OK_NOT_CONFIRMED.name(), validated.getFields().get("updateState"));
        assertEquals(CardScreenConstants.MSG_UPDATE_PROMPT_CONFIRM, validated.getMessage());
        assertEquals(true, validated.getFields().get("confirmPending"));

        // Step 3: PF5 -> commits to DB, preserves expiry day "31"
        ScreenResponse saved = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "ALICE JOHNSON", "N", "11", "2030", "31", CardScreenConstants.AID_PF5, null),
                validated.getCommarea());
        assertFalse(saved.hasErrors());
        assertEquals(MessageSeverity.SUCCESS, saved.getMessageSeverity());
        assertEquals(CardUpdateState.CHANGES_OKAYED_AND_DONE.name(), saved.getFields().get("updateState"));
        assertEquals(CardScreenConstants.MSG_UPDATE_SUCCESS, saved.getMessage());
        assertEquals("ALICE JOHNSON", sampleCard.getEmbossedName());
        assertEquals("2030-11-31", sampleCard.getExpirationDate());
        assertEquals("N", sampleCard.getActiveStatus());
        verify(cardRepository).save(sampleCard);
    }

    @Test
    void detectsNoChangesWithRespectToFetchedValues() {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(sampleCard));

        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
        commarea.setAcctId("10000000001");
        commarea.setCardNum("4000123456789012");

        ScreenResponse fetched = service.openScreen(commarea);
        ScreenResponse unchanged = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "alice smith", "Y", "07", "2028", "31", CardScreenConstants.AID_ENTER, null),
                fetched.getCommarea());

        assertTrue(unchanged.hasErrors());
        assertEquals(CardScreenConstants.MSG_NO_CHANGES_DETECTED, unchanged.getMessage());
        assertEquals(CardUpdateState.SHOW_DETAILS.name(), unchanged.getFields().get("updateState"));
    }

    @Test
    void rejectsInvalidEmbossedNameStatusAndExpiry() {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(sampleCard));

        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
        commarea.setAcctId("10000000001");
        commarea.setCardNum("4000123456789012");

        ScreenResponse fetched = service.openScreen(commarea);

        ScreenResponse badName = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "ALICE 999", "Y", "07", "2028", "31", CardScreenConstants.AID_ENTER, null),
                fetched.getCommarea().copy());
        assertTrue(badName.hasErrors());
        assertEquals(CardScreenConstants.MSG_NAME_MUST_BE_ALPHA, badName.getMessage());
        assertEquals(CardUpdateState.CHANGES_NOT_OK.name(), badName.getFields().get("updateState"));

        ScreenResponse badStatus = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "ALICE SMITH", "X", "07", "2028", "31", CardScreenConstants.AID_ENTER, null),
                fetched.getCommarea().copy());
        assertTrue(badStatus.hasErrors());
        assertEquals(CardScreenConstants.MSG_STATUS_MUST_BE_YES_NO, badStatus.getMessage());

        ScreenResponse badMonth = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "ALICE SMITH", "Y", "13", "2028", "31", CardScreenConstants.AID_ENTER, null),
                fetched.getCommarea().copy());
        assertTrue(badMonth.hasErrors());
        assertEquals(CardScreenConstants.MSG_EXPIRY_MONTH_INVALID, badMonth.getMessage());

        ScreenResponse badYear = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "ALICE SMITH", "Y", "07", "1940", "31", CardScreenConstants.AID_ENTER, null),
                fetched.getCommarea().copy());
        assertTrue(badYear.hasErrors());
        assertEquals(CardScreenConstants.MSG_EXPIRY_YEAR_INVALID, badYear.getMessage());
    }

    @Test
    void optimisticConcurrencyCheckDetectsConcurrentModificationOnSave() {
        CardEntity concurrentModified = new CardEntity(
                "4000123456789012", 10000000001L, 321, "CONCURRENT USER", "2028-07-31", "Y");
        when(cardRepository.findById("4000123456789012"))
                .thenReturn(Optional.of(sampleCard))
                .thenReturn(Optional.of(concurrentModified));

        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
        commarea.setAcctId("10000000001");
        commarea.setCardNum("4000123456789012");

        ScreenResponse fetched = service.openScreen(commarea);
        ScreenResponse validated = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "ALICE UPDATED", "Y", "08", "2029", "31", CardScreenConstants.AID_ENTER, null),
                fetched.getCommarea());
        assertFalse(validated.hasErrors());

        ScreenResponse conflict = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "ALICE UPDATED", "Y", "08", "2029", "31", CardScreenConstants.AID_PF5, null),
                validated.getCommarea());

        assertTrue(conflict.hasErrors());
        assertEquals(CardScreenConstants.MSG_DATA_CHANGED_BEFORE_UPDATE, conflict.getMessage());
        assertEquals(CardUpdateState.SHOW_DETAILS.name(), conflict.getFields().get("updateState"));
        CardDetailDto refreshed = (CardDetailDto) conflict.getFields().get("card");
        assertEquals("CONCURRENT USER", refreshed.embossedName());
        verify(cardRepository, never()).save(any());
    }

    @Test
    void pf12CancelsEditsAndReloadsFromDatabase() {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(sampleCard));

        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
        commarea.setAcctId("10000000001");
        commarea.setCardNum("4000123456789012");

        ScreenResponse fetched = service.openScreen(commarea);
        ScreenResponse validated = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "TEMP NAME", "N", "09", "2029", "31", CardScreenConstants.AID_ENTER, null),
                fetched.getCommarea());

        ScreenResponse cancelled = service.process(
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "TEMP NAME", "N", "09", "2029", "31", CardScreenConstants.AID_PF12, null),
                validated.getCommarea());

        assertFalse(cancelled.hasErrors());
        assertEquals(CardUpdateState.SHOW_DETAILS.name(), cancelled.getFields().get("updateState"));
        CardDetailDto reloaded = (CardDetailDto) cancelled.getFields().get("card");
        assertEquals("ALICE SMITH", reloaded.embossedName());
    }

    @Test
    void directRestUpdateDetectsOptimisticConcurrencyConflict() {
        when(cardRepository.findById("4000123456789012")).thenReturn(Optional.of(sampleCard));

        CardDetailDto staleSnapshot = new CardDetailDto(
                "10000000001", "4000123456789012", 321,
                "OLD NAME BEFORE CONCURRENT EDIT", "07", "2028", "31", "2028-07-31", "Y");

        ScreenResponse conflict = service.updateCardDirect("4000123456789012",
                new CardUpdateRequest("10000000001", "4000123456789012",
                        "NEW NAME", "Y", "08", "2029", "31", CardScreenConstants.AID_PF5, staleSnapshot));

        assertTrue(conflict.hasErrors());
        assertEquals(CardScreenConstants.MSG_DATA_CHANGED_BEFORE_UPDATE, conflict.getMessage());
        verify(cardRepository, never()).save(any());
    }
}
