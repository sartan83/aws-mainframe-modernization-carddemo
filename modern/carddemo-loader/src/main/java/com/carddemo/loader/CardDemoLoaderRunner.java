package com.carddemo.loader;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * Optional Spring Boot {@link ApplicationRunner} that executes {@link CardDemoDataLoaderService}
 * on startup when {@code carddemo.loader.enabled=true}.
 */
@Component
@ConditionalOnProperty(prefix = "carddemo.loader", name = "enabled", havingValue = "true")
public class CardDemoLoaderRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CardDemoLoaderRunner.class);

    private final CardDemoDataLoaderService loaderService;
    private final CardDemoLoaderProperties properties;

    public CardDemoLoaderRunner(
            CardDemoDataLoaderService loaderService,
            CardDemoLoaderProperties properties) {
        this.loaderService = loaderService;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        Path root = (properties.getRepoRoot() != null && !properties.getRepoRoot().isBlank())
                ? Path.of(properties.getRepoRoot())
                : CardDemoDataLoaderService.locateRepoRoot();
        DataFormat format = properties.getFormat() != null ? properties.getFormat() : DataFormat.EBCDIC;

        DataLoadReport report = properties.isCleanBeforeLoad()
                ? loaderService.cleanAndLoad(root, format)
                : loaderService.loadAll(root, format);

        log.info("CardDemo data load completed (format={}, totalRows={}, skippedPlaceholders={}, sumCurrBal={}, sumTranAmt={}, checksum={})",
                report.format(),
                report.totalRows(),
                report.skippedPlaceholderRecords(),
                report.sumCurrBal(),
                report.sumTranAmt(),
                report.overallChecksum());
    }
}
