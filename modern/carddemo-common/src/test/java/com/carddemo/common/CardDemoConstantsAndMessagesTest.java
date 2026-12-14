package com.carddemo.common;

import com.carddemo.common.CardDemoConstants.MenuOption;
import com.carddemo.common.CardDemoMessages.AbendData;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CardDemoConstantsAndMessagesTest {

    @Test
    void preservesExactCottl01yAndCsmsg01yLengths() {
        assertEquals(40, CardDemoConstants.TITLE_01.length());
        assertEquals(40, CardDemoConstants.TITLE_02.length());
        assertEquals(40, CardDemoConstants.THANK_YOU_TITLE.length());
        assertEquals("AWS Mainframe Modernization", CardDemoConstants.TITLE_01_TRIMMED);
        assertEquals("CardDemo", CardDemoConstants.TITLE_02_TRIMMED);

        assertEquals(49, CardDemoMessages.MSG_THANK_YOU_FIXED.length());
        assertEquals(49, CardDemoMessages.MSG_INVALID_KEY_FIXED.length());
        assertEquals("Thank you for using CardDemo application...", CardDemoMessages.MSG_THANK_YOU);
        assertEquals("Invalid key pressed. Please see below...", CardDemoMessages.MSG_INVALID_KEY);
    }

    @Test
    void exposesAllMainAndAdminMenuOptions() {
        assertEquals(CardDemoConstants.MAIN_MENU_OPTION_COUNT, CardDemoConstants.MAIN_MENU_OPTIONS.size());
        assertEquals(11, CardDemoConstants.MAIN_MENU_OPTIONS.size());

        MenuOption billPay = CardDemoConstants.findMainMenuOption(10).orElseThrow();
        assertEquals("Bill Payment", billPay.name());
        assertEquals("COBIL00C", billPay.programName());
        assertFalse(billPay.isAdminOnly());
        assertTrue(CardDemoConstants.findMainMenuOption(99).isEmpty());

        assertEquals(CardDemoConstants.ADMIN_MENU_OPTION_COUNT, CardDemoConstants.ADMIN_MENU_OPTIONS.size());
        assertEquals(6, CardDemoConstants.ADMIN_MENU_OPTIONS.size());

        MenuOption tranType = CardDemoConstants.findAdminMenuOption(5).orElseThrow();
        assertEquals("COTRTLIC", tranType.programName());
        assertTrue(tranType.isAdminOnly());
    }

    @Test
    void formatsAbendDataFromCsmsg02y() {
        AbendData abend = AbendData.of("9999", "COACTVWC", "FILE NOT FOUND", "Error reading ACCTDAT");
        assertEquals("ABEND 9999 in COACTVWC: Error reading ACCTDAT (FILE NOT FOUND)", abend.formattedSummary());
    }
}
