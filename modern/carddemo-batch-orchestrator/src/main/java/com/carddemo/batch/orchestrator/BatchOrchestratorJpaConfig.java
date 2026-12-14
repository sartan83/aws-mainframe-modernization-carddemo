package com.carddemo.batch.orchestrator;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Ensures CardDemo JPA entities and repositories from {@code carddemo-data} are registered when
 * the batch orchestrator is loaded by {@code CardDemoApplication} or standalone module tests.
 */
@Configuration
@EntityScan(basePackages = "com.carddemo.data.entity")
@EnableJpaRepositories(basePackages = "com.carddemo.data.repository")
public class BatchOrchestratorJpaConfig {
}
