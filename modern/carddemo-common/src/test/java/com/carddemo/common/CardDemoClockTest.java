package com.carddemo.common;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardDemoClockTest {

    @Test
    void formatsDeterministicFixedTimestamps() {
        CardDemoClock clock = CardDemoClock.fixed(
                LocalDateTime.of(2022, 7, 19, 23, 15, 58, 654_321_000),
                ZoneOffset.UTC);

        assertEquals("07/19/22", clock.formattedDateMmDdYy());
        assertEquals("23:15:58", clock.formattedTimeHhMmSs());
        assertEquals("2022-07-19", clock.formattedDateYyyyMmDd());
        assertEquals("20220719", clock.formattedDateYyyyMmDdCompact());
        assertEquals("2022-07-19 23:15:58.654321", clock.formattedTimestamp());
    }
}
