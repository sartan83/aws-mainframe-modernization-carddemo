package com.carddemo.common;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaitUtilityTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-01-15T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void convertsCentisecondsToDurationWithoutRealSleep() {
        List<Duration> slept = new ArrayList<>();
        WaitUtility waitUtility = new WaitUtility(FIXED_CLOCK, slept::add);

        Duration result = waitUtility.waitCentiseconds(500);
        assertEquals(Duration.ofSeconds(5), result);
        assertEquals(List.of(Duration.ofSeconds(5)), slept);
    }

    @Test
    void parsesCobswaitSysinParmValue() {
        List<Duration> slept = new ArrayList<>();
        WaitUtility waitUtility = new WaitUtility(FIXED_CLOCK, slept::add);

        Duration result = waitUtility.waitFromParm("00000300");
        assertEquals(Duration.ofMillis(3000), result);
        assertEquals(1, slept.size());

        Duration padded = waitUtility.waitFromParm("  25 ");
        assertEquals(Duration.ofMillis(250), padded);
        assertEquals(2, slept.size());
    }

    @Test
    void skipsSleeperWhenZeroAndValidatesBadInputs() {
        List<Duration> slept = new ArrayList<>();
        WaitUtility waitUtility = new WaitUtility(FIXED_CLOCK, slept::add);

        assertEquals(Duration.ZERO, waitUtility.waitCentiseconds(0));
        assertTrue(slept.isEmpty());

        assertThrows(IllegalArgumentException.class, () -> waitUtility.waitCentiseconds(-1));
        assertThrows(IllegalArgumentException.class, () -> waitUtility.waitFromParm(""));
        assertThrows(IllegalArgumentException.class, () -> waitUtility.waitFromParm("ABCD"));
        assertThrows(IllegalArgumentException.class, () -> waitUtility.waitDuration(Duration.ofMillis(-5)));
    }

    @Test
    void restoresInterruptStatusOnInterruptedException() {
        WaitUtility waitUtility = new WaitUtility(FIXED_CLOCK, d -> {
            throw new InterruptedException("simulated");
        });

        try {
            assertThrows(IllegalStateException.class, () -> waitUtility.waitCentiseconds(10));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted(); // clear interrupt flag for test runner
        }
    }

    @Test
    void noOpFactoryProvidesClock() {
        WaitUtility noOp = WaitUtility.noOp(FIXED_CLOCK);
        assertEquals(FIXED_CLOCK, noOp.getClock());
        assertEquals(Duration.ofSeconds(1), noOp.waitCentiseconds(100));
    }
}
