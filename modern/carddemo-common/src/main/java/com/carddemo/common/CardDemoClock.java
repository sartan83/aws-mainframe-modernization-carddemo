package com.carddemo.common;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Injectable business clock bean providing deterministic timestamps for both
 * online CICS screen headers ({@code CSDAT01Y.cpy}) and batch posting/statement jobs.
 */
@Component
public class CardDemoClock {

    private static final DateTimeFormatter MM_DD_YY = DateTimeFormatter.ofPattern(CardDemoConstants.DATE_PATTERN_MM_DD_YY);
    private static final DateTimeFormatter HH_MM_SS = DateTimeFormatter.ofPattern(CardDemoConstants.TIME_PATTERN_HH_MM_SS);
    private static final DateTimeFormatter YYYY_MM_DD = DateTimeFormatter.ofPattern(CardDemoConstants.DATE_PATTERN_YYYY_MM_DD);
    private static final DateTimeFormatter YYYYMMDD = DateTimeFormatter.ofPattern(CardDemoConstants.DATE_PATTERN_YYYYMMDD);
    private static final DateTimeFormatter DB2_TIMESTAMP = DateTimeFormatter.ofPattern(CardDemoConstants.TIMESTAMP_PATTERN);

    private final Clock clock;

    public CardDemoClock() {
        this(Clock.systemDefaultZone());
    }

    public CardDemoClock(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public static CardDemoClock fixed(Instant instant, ZoneId zoneId) {
        return new CardDemoClock(Clock.fixed(instant, zoneId));
    }

    public static CardDemoClock fixed(LocalDateTime dateTime, ZoneId zoneId) {
        return new CardDemoClock(Clock.fixed(dateTime.atZone(zoneId).toInstant(), zoneId));
    }

    public Clock clock() {
        return clock;
    }

    public Instant instant() {
        return clock.instant();
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public LocalTime currentTime() {
        return LocalTime.now(clock);
    }

    public String formattedDateMmDdYy() {
        return today().format(MM_DD_YY);
    }

    public String formattedTimeHhMmSs() {
        return currentTime().format(HH_MM_SS);
    }

    public String formattedDateYyyyMmDd() {
        return today().format(YYYY_MM_DD);
    }

    public String formattedDateYyyyMmDdCompact() {
        return today().format(YYYYMMDD);
    }

    public String formattedTimestamp() {
        return now().format(DB2_TIMESTAMP);
    }
}
