package com.carddemo.batch.posting;

import com.carddemo.common.CardDemoClock;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@SpringBootApplication(scanBasePackages = "com.carddemo")
@EntityScan(basePackages = "com.carddemo.data.entity")
@EnableJpaRepositories(basePackages = "com.carddemo.data.repository")
public class BatchPostingTestApplication {

    public static final LocalDateTime FIXED_TEST_TIME = LocalDateTime.of(2022, 7, 19, 12, 0, 0);

    @Bean
    @Primary
    public CardDemoClock fixedTestClock() {
        return CardDemoClock.fixed(FIXED_TEST_TIME, ZoneOffset.UTC);
    }
}
