package com.carddemo.online.billpay;

import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.context.annotation.Configuration;

/**
 * Registers {@code com.carddemo.data} as an auto-configuration package so Spring Boot
 * discovers {@code carddemo-data} JPA entities and repositories without conflicting
 * with other modules or explicit {@code @EnableJpaRepositories} declarations.
 */
@Configuration
@AutoConfigurationPackage(basePackages = "com.carddemo.data")
public class BillPaymentConfiguration {
}
