package com.carddemo.online.extensions;

import com.carddemo.common.CardDemoCommonModule;
import com.carddemo.data.CardDemoDataModule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardDemoOnlineExtensionsModuleTest {

    @Test
    void moduleAndDependenciesAreAccessible() {
        assertEquals("carddemo-online-extensions", CardDemoOnlineExtensionsModule.MODULE_NAME);
        assertEquals("carddemo-common", CardDemoCommonModule.MODULE_NAME);
        assertEquals("carddemo-data", CardDemoDataModule.MODULE_NAME);
    }
}
