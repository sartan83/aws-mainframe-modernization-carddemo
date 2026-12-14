package com.carddemo.batch.migration;

import com.carddemo.common.CardDemoCommonModule;
import com.carddemo.data.CardDemoDataModule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardDemoBatchMigrationModuleTest {

    @Test
    void moduleAndDependenciesAreAccessible() {
        assertEquals("carddemo-batch-migration", CardDemoBatchMigrationModule.MODULE_NAME);
        assertEquals("carddemo-common", CardDemoCommonModule.MODULE_NAME);
        assertEquals("carddemo-data", CardDemoDataModule.MODULE_NAME);
    }
}
