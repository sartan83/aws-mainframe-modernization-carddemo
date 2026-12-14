package com.carddemo.common;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenResponseAndPagingTest {

    @Test
    void buildsScreenResponseWithFieldsAndFieldErrors() {
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId("USER0001");

        ScreenResponse ok = ScreenResponse.success("COMEN01", "Welcome", commarea);
        assertEquals("COMEN01", ok.getNextScreen());
        assertEquals("Welcome", ok.getMessage());
        assertEquals(MessageSeverity.SUCCESS, ok.getMessageSeverity());
        assertFalse(ok.hasErrors());

        ScreenResponse err = ScreenResponse.builder("COTRN02")
                .message("Orig Date - Not a valid date...")
                .messageSeverity(MessageSeverity.ERROR)
                .commarea(commarea)
                .field("origDate", "2022-13-40")
                .fieldError("origDate", "Invalid month", "2517")
                .build();

        assertTrue(err.hasErrors());
        assertEquals("2022-13-40", err.getFields().get("origDate"));
        assertEquals(1, err.getFieldErrors().size());
        assertEquals("2517", err.getFieldErrors().get(0).code());
        assertThrows(UnsupportedOperationException.class, () -> err.getFields().put("x", "y"));
    }

    @Test
    void computesPagingResultFlagsAndPages() {
        PagingResult<String> page1 = PagingResult.of(List.of("A", "B", "C"), 1, 3, 7, "A", "C");
        assertFalse(page1.hasPrevious());
        assertTrue(page1.hasNext());
        assertEquals(3, page1.totalPages());
        assertFalse(page1.isEmpty());
        assertEquals("A", page1.firstKey());
        assertEquals("C", page1.lastKey());

        PagingResult<String> lastPage = PagingResult.of(List.of("G"), 3, 3, 7, "G", "G");
        assertTrue(lastPage.hasPrevious());
        assertFalse(lastPage.hasNext());

        PagingResult<String> empty = PagingResult.empty(10);
        assertTrue(empty.isEmpty());
        assertEquals(0, empty.totalPages());
        assertFalse(empty.hasPrevious());
        assertFalse(empty.hasNext());

        assertThrows(IllegalArgumentException.class, () -> PagingResult.of(List.of(), 0, 10, 0, null, null));
        assertThrows(IllegalArgumentException.class, () -> PagingResult.of(List.of(), 1, 0, 0, null, null));
    }
}
