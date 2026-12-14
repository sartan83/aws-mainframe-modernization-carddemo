package com.carddemo.online.accounts;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;

/**
 * Test-only Spring Boot application bootstrap (never placed in {@code src/main}).
 */
@SpringBootApplication(
        scanBasePackages = {"com.carddemo.online.accounts", "com.carddemo.common"},
        exclude = {DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class}
)
public class CardDemoOnlineAccountsTestApplication {
}
