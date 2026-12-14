package com.carddemo.batch.statements;

import com.carddemo.common.CardDemoClock;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@SpringBootApplication(scanBasePackages = "com.carddemo")
public class BatchStatementsTestApplication {

    public static final LocalDateTime FIXED_TEST_TIME = LocalDateTime.of(2022, 7, 19, 12, 0, 0);

    @Bean
    @Primary
    public CardDemoClock fixedTestClock() {
        return CardDemoClock.fixed(FIXED_TEST_TIME, ZoneOffset.UTC);
    }
}
