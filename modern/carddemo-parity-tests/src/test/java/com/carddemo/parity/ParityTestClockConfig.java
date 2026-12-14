package com.carddemo.parity;

import com.carddemo.common.CardDemoClock;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Provides a deterministic {@link CardDemoClock} pinned to {@code 2022-07-19 12:00:00 UTC},
 * matching the {@code faketime -f "@2022-07-19 12:00:00"} clock used by {@code tools/golden/golden.py}.
 */
@TestConfiguration
public class ParityTestClockConfig {

    public static final String FIXED_TIME_STR = "2022-07-19 12:00:00";
    public static final String FIXED_PARM_DATE = "2022-07-19";
    public static final LocalDateTime FIXED_DATE_TIME = LocalDateTime.of(2022, 7, 19, 12, 0, 0);

    @Bean
    @Primary
    public CardDemoClock parityFixedClock() {
        return CardDemoClock.fixed(FIXED_DATE_TIME, ZoneOffset.UTC);
    }
}
