package com.carddemo.batch.migration.config;

import com.carddemo.data.CardDemoDataModule;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Configuration;

/**
 * Adds {@code com.carddemo.data} to Spring Boot's auto-configuration packages so the shared JPA
 * entities and repositories used by CBEXPORT/CBIMPORT are registered by Boot's JPA auto-configuration
 * in whichever application hosts this module. Registration is additive and safe to repeat.
 */
@Configuration(proxyBeanMethods = false)
@AutoConfigurationPackage(basePackageClasses = CardDemoDataModule.class)
public class BatchMigrationDataConfiguration {
}
