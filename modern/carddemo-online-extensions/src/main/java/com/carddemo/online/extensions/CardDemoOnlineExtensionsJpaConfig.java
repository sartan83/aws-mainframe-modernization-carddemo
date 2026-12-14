package com.carddemo.online.extensions;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Registers CardDemo JPA entities and repositories when the extensions module is
 * component-scanned by a host application (such as {@code CardDemoApplication})
 * whose own package is outside {@code com.carddemo.data}.
 */
@Configuration
@ConditionalOnProperty(name = "carddemo.extensions.jpa.enabled", havingValue = "true", matchIfMissing = true)
@EntityScan(basePackages = "com.carddemo.data.entity")
@EnableJpaRepositories(basePackages = "com.carddemo.data.repository")
public class CardDemoOnlineExtensionsJpaConfig {
}
