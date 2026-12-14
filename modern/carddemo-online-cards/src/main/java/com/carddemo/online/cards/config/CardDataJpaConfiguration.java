package com.carddemo.online.cards.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Enables JPA entity scanning and repository registration for {@code carddemo-data}
 * when {@code carddemo-online-cards} is loaded in an application context (such as {@code carddemo-app})
 * whose base package does not cover {@code com.carddemo.data}.
 */
@Configuration
@ConditionalOnProperty(
        name = "carddemo.online.cards.jpa-enabled",
        havingValue = "true",
        matchIfMissing = true)
@EntityScan(basePackages = "com.carddemo.data.entity")
@EnableJpaRepositories(basePackages = "com.carddemo.data.repository")
public class CardDataJpaConfiguration {
}
