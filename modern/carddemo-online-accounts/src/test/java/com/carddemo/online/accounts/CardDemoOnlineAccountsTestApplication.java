package com.carddemo.online.accounts;

import com.carddemo.online.accounts.config.CardDemoAccountsDataConfig;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * Test-only Spring Boot application bootstrap (never placed in {@code src/main}).
 */
@SpringBootApplication(
        exclude = {DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class}
)
@ComponentScan(
        basePackages = {"com.carddemo.online.accounts", "com.carddemo.common"},
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = CardDemoAccountsDataConfig.class
        )
)
public class CardDemoOnlineAccountsTestApplication {
}
