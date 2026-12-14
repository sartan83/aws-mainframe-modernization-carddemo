package com.carddemo.batch.orchestrator;

import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = {
        "com.carddemo.common",
        "com.carddemo.data",
        "com.carddemo.batch.orchestrator"
})
public class CardDemoBatchOrchestratorTestApplication {
}
