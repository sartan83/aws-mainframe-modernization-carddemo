package com.carddemo.loader;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Spring configuration for {@code carddemo-loader}, ensuring {@code carddemo-data}
 * JPA entities and repositories are registered regardless of the host application package.
 */
@Configuration
@EntityScan("com.carddemo.data.entity")
@EnableJpaRepositories("com.carddemo.data.repository")
@EnableConfigurationProperties(CardDemoLoaderProperties.class)
public class CardDemoLoaderConfiguration {
}
