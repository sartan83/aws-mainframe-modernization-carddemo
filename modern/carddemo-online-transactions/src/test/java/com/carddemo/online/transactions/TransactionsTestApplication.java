package com.carddemo.online.transactions;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Test-only Spring Boot bootstrapper for {@code @WebMvcTest} slices in
 * {@code carddemo-online-transactions}. Never placed in {@code src/main}.
 */
@SpringBootApplication(scanBasePackages = {
        "com.carddemo.common",
        "com.carddemo.online.transactions"
})
public class TransactionsTestApplication {
}
