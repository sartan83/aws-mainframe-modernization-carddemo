package com.carddemo.e2e;

import com.carddemo.app.CardDemoApplication;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardDemoE2eModuleTest {

    @Test
    void moduleAndDependenciesAreAccessible() {
        assertEquals("carddemo-e2e", CardDemoE2eModule.MODULE_NAME);
        assertEquals("CardDemoApplication", CardDemoApplication.class.getSimpleName());
    }
}
