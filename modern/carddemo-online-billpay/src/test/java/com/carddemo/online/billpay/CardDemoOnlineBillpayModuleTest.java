package com.carddemo.online.billpay;

import com.carddemo.common.CardDemoCommonModule;
import com.carddemo.data.CardDemoDataModule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardDemoOnlineBillpayModuleTest {

    @Test
    void moduleAndDependenciesAreAccessible() {
        assertEquals("carddemo-online-billpay", CardDemoOnlineBillpayModule.MODULE_NAME);
        assertEquals("carddemo-common", CardDemoCommonModule.MODULE_NAME);
        assertEquals("carddemo-data", CardDemoDataModule.MODULE_NAME);
    }
}
