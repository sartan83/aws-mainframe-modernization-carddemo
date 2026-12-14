package com.carddemo.parity;

import com.carddemo.app.CardDemoApplication;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardDemoParityTestsModuleTest {

    @Test
    void moduleAndDependenciesAreAccessible() {
        assertEquals("carddemo-parity-tests", CardDemoParityTestsModule.MODULE_NAME);
        assertEquals("CardDemoApplication", CardDemoApplication.class.getSimpleName());
    }
}
