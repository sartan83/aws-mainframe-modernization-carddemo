package com.carddemo.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CardDemoCommareaTest {

    @Test
    void tracksAuthenticationUserRolesAndContext() {
        CardDemoCommarea commarea = new CardDemoCommarea();
        assertFalse(commarea.isAuthenticated());
        assertTrue(commarea.isEnter());
        assertFalse(commarea.isReenter());
        assertEquals("CARDDEMO_COMMAREA", CardDemoCommarea.SESSION_ATTRIBUTE_KEY);

        commarea.setUserId("ADMIN001");
        commarea.setUserType(CardDemoCommarea.USER_TYPE_ADMIN);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        assertTrue(commarea.isAuthenticated());
        assertTrue(commarea.isAdmin());
        assertFalse(commarea.isRegularUser());
        assertTrue(commarea.isReenter());

        commarea.setUserType(CardDemoCommarea.USER_TYPE_USER);
        assertTrue(commarea.isRegularUser());
        assertFalse(commarea.isAdmin());
    }

    @Test
    void transitionsAndResetsForSignoff() {
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setToTranId(CardDemoConstants.TRAN_SIGNON);
        commarea.setToProgram(CardDemoConstants.PGM_SIGNON);
        commarea.setUserId("USER0001");
        commarea.setUserType(CardDemoCommarea.USER_TYPE_USER);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);
        commarea.setAcctId("00000000001");
        commarea.setCardNum("4000200030004001");
        commarea.setCustId("000000001");
        commarea.putScreenData("page", 2);

        commarea.transitionTo(CardDemoConstants.TRAN_MAIN_MENU, CardDemoConstants.PGM_MAIN_MENU);
        assertEquals(CardDemoConstants.TRAN_SIGNON, commarea.getFromTranId());
        assertEquals(CardDemoConstants.PGM_SIGNON, commarea.getFromProgram());
        assertEquals(CardDemoConstants.TRAN_MAIN_MENU, commarea.getToTranId());
        assertEquals(CardDemoConstants.PGM_MAIN_MENU, commarea.getToProgram());
        assertTrue(commarea.isEnter());

        commarea.resetForSignoff();
        assertFalse(commarea.isAuthenticated());
        assertNull(commarea.getAcctId());
        assertNull(commarea.getCardNum());
        assertNull(commarea.getCustId());
        assertTrue(commarea.getScreenData().isEmpty());
        assertEquals(CardDemoConstants.TRAN_SIGNON, commarea.getToTranId());
    }

    @Test
    void copiesAllFieldsWithIsolatedScreenData() {
        CardDemoCommarea original = new CardDemoCommarea();
        original.setUserId("USER0001");
        original.setUserType(CardDemoCommarea.USER_TYPE_USER);
        original.setCustId("000000042");
        original.setCustFirstName("JANE");
        original.setCustMiddleName("M");
        original.setCustLastName("DOE");
        original.setAcctId("00000000042");
        original.setAcctStatus("Y");
        original.setCardNum("4000111122223333");
        original.setLastMap("COMEN1A");
        original.setLastMapset("COMEN01");
        original.putScreenData("cursor", "TXN001");

        CardDemoCommarea copy = original.copy();
        assertNotSame(original, copy);
        assertEquals(original, copy);
        assertEquals(original.hashCode(), copy.hashCode());

        copy.putScreenData("cursor", "TXN002");
        assertEquals("TXN001", original.getScreenDataValue("cursor"));
    }
}
