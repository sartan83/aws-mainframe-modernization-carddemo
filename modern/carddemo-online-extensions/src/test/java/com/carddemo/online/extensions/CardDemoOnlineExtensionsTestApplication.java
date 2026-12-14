package com.carddemo.online.extensions;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;

/**
 * Test-only {@link SpringBootApplication} entry point for MockMvc slices.
 * Production {@code src/main} intentionally contains no {@code @SpringBootApplication}.
 */
@SpringBootApplication(exclude = {
        DataSourceAutoConfiguration.class,
        HibernateJpaAutoConfiguration.class
})
public class CardDemoOnlineExtensionsTestApplication {
}
