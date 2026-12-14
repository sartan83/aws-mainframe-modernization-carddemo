package com.carddemo.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardDemoCommonModuleTest {

    @Test
    void moduleNameIsSet() {
        assertEquals("carddemo-common", CardDemoCommonModule.MODULE_NAME);
    }
}
