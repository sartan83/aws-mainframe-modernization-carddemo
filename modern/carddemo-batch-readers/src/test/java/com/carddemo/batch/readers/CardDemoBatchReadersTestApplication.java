package com.carddemo.batch.readers;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = {
        "com.carddemo.batch.readers",
        "com.carddemo.data",
        "com.carddemo.common"
})
@EntityScan("com.carddemo.data.entity")
@EnableJpaRepositories("com.carddemo.data.repository")
public class CardDemoBatchReadersTestApplication {
}
