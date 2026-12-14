package com.carddemo.batch.migration;

import com.carddemo.common.CardDemoClock;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@SpringBootApplication
public class BatchMigrationTestApplication {

    public static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 12, 14, 10, 15, 30, 450_000_000);

    @Bean
    public CardDemoClock cardDemoClock() {
        return CardDemoClock.fixed(FIXED_NOW, ZoneOffset.UTC);
    }
}
