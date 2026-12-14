package com.carddemo.online.accounts.config;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Ensures {@code carddemo-data} JPA entities and Spring Data repositories are registered
 * when {@code carddemo-online-accounts} is loaded inside {@code com.carddemo.app.CardDemoApplication}.
 */
@Configuration
@EntityScan(basePackages = "com.carddemo.data.entity")
@EnableJpaRepositories(basePackages = "com.carddemo.data.repository")
public class CardDemoAccountsDataConfig {
}
