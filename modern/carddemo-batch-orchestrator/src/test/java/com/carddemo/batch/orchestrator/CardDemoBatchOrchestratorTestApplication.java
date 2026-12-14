package com.carddemo.batch.orchestrator;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = {
        "com.carddemo.common",
        "com.carddemo.data",
        "com.carddemo.batch.orchestrator"
})
@EntityScan(basePackages = "com.carddemo.data.entity")
@EnableJpaRepositories(basePackages = "com.carddemo.data.repository")
public class CardDemoBatchOrchestratorTestApplication {
}
