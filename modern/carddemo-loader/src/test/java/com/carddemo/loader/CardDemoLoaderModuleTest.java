package com.carddemo.loader;

import com.carddemo.common.CardDemoCommonModule;
import com.carddemo.data.CardDemoDataModule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardDemoLoaderModuleTest {

    @Test
    void moduleAndDependenciesAreAccessible() {
        assertEquals("carddemo-loader", CardDemoLoaderModule.MODULE_NAME);
        assertEquals("carddemo-common", CardDemoCommonModule.MODULE_NAME);
        assertEquals("carddemo-data", CardDemoDataModule.MODULE_NAME);
    }
}
