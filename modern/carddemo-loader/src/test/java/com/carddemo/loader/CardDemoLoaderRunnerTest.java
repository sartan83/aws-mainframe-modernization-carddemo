package com.carddemo.loader;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Testcontainers
@SpringBootTest(classes = CardDemoLoaderTestApplication.class)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true",
        "carddemo.loader.enabled=true",
        "carddemo.loader.format=EBCDIC",
        "carddemo.loader.clean-before-load=true"
})
class CardDemoLoaderRunnerTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private CardDemoLoaderRunner runner;

    @Autowired
    private CardDemoDataLoaderService loaderService;

    @Test
    void runnerAutoLoadsAllSampleTablesWhenEnabled() {
        assertNotNull(runner);
        DataLoadReport report = loaderService.verifyDatabase(DataFormat.EBCDIC, 1L);
        assertEquals(859L, report.totalRows());
        assertEquals(10L, report.rowCount(CardDemoDataLoaderService.TABLE_USRSEC));
        assertEquals(300L, report.rowCount(CardDemoDataLoaderService.TABLE_TRANSACT));
        assertEquals(21L, report.rowCount(CardDemoDataLoaderService.TABLE_PENDING_AUTH_SUMMARY));
        assertEquals(202L, report.rowCount(CardDemoDataLoaderService.TABLE_PENDING_AUTH_DETAIL));
    }
}
