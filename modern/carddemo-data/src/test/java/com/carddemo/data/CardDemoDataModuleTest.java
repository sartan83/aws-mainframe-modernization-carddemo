package com.carddemo.data;

import com.carddemo.common.CardDemoCommonModule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardDemoDataModuleTest {

    @Test
    void moduleAndDependencyAreAccessible() {
        assertEquals("carddemo-data", CardDemoDataModule.MODULE_NAME);
        assertEquals("carddemo-common", CardDemoCommonModule.MODULE_NAME);
    }
}
