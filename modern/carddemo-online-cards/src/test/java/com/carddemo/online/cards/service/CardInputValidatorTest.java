package com.carddemo.online.cards.service;

import com.carddemo.online.cards.model.CardScreenConstants;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CardInputValidatorTest {

    @Test
    void validatesAccountIdOptionalAndRequired() {
        var blankOptional = CardInputValidator.validateAccountId("   ", false);
        assertTrue(blankOptional.isBlank());
        assertNull(blankOptional.errorMessage());

        var blankRequired = CardInputValidator.validateAccountId("*", true);
        assertTrue(blankRequired.isBlank());
        assertEquals(CardScreenConstants.MSG_ACCT_NOT_PROVIDED, blankRequired.errorMessage());

        var zerosRequired = CardInputValidator.validateAccountId("00000000000", true);
        assertTrue(zerosRequired.isBlank());
        assertEquals(CardScreenConstants.MSG_ACCT_NOT_PROVIDED, zerosRequired.errorMessage());

        var invalidShort = CardInputValidator.validateAccountId("12345", false);
        assertTrue(invalidShort.isInvalid());
        assertEquals(CardScreenConstants.MSG_ACCT_FILTER_INVALID, invalidShort.errorMessage());

        var invalidAlpha = CardInputValidator.validateAccountId("1234567890A", true);
        assertTrue(invalidAlpha.isInvalid());
        assertEquals(CardScreenConstants.MSG_ACCT_FILTER_INVALID, invalidAlpha.errorMessage());

        var valid = CardInputValidator.validateAccountId("00000000123", true);
        assertTrue(valid.isValid());
        assertEquals(123L, valid.acctId());
        assertEquals("00000000123", valid.normalizedAcctId());
    }

    @Test
    void validatesCardNumber16Digits() {
        var blankOptional = CardInputValidator.validateCardNumber("", false);
        assertTrue(blankOptional.isBlank());

        var blankRequired = CardInputValidator.validateCardNumber("0000000000000000", true);
        assertTrue(blankRequired.isBlank());
        assertEquals(CardScreenConstants.MSG_CARD_NOT_PROVIDED, blankRequired.errorMessage());

        var shortNum = CardInputValidator.validateCardNumber("400012345678901", true);
        assertTrue(shortNum.isInvalid());
        assertEquals(CardScreenConstants.MSG_CARD_FILTER_INVALID, shortNum.errorMessage());

        var nonNumeric = CardInputValidator.validateCardNumber("400012345678901X", false);
        assertTrue(nonNumeric.isInvalid());
        assertEquals(CardScreenConstants.MSG_CARD_FILTER_INVALID, nonNumeric.errorMessage());

        var valid = CardInputValidator.validateCardNumber("4000123456789012", true);
        assertTrue(valid.isValid());
        assertEquals("4000123456789012", valid.normalizedCardNum());
    }

    @Test
    void validatesEmbossedName() {
        var blank = CardInputValidator.validateEmbossedName("   ");
        assertFalse(blank.valid());
        assertEquals(CardScreenConstants.MSG_NAME_NOT_PROVIDED, blank.errorMessage());

        var digits = CardInputValidator.validateEmbossedName("JOHN DOE 123");
        assertFalse(digits.valid());
        assertEquals(CardScreenConstants.MSG_NAME_MUST_BE_ALPHA, digits.errorMessage());

        var punctuation = CardInputValidator.validateEmbossedName("JANE O'CONNOR");
        assertFalse(punctuation.valid());
        assertEquals(CardScreenConstants.MSG_NAME_MUST_BE_ALPHA, punctuation.errorMessage());

        var valid = CardInputValidator.validateEmbossedName("Jane Marie Doe");
        assertTrue(valid.valid());
        assertEquals("Jane Marie Doe", valid.normalizedValue());
    }

    @Test
    void validatesActiveStatusYesNo() {
        assertTrue(CardInputValidator.validateActiveStatus("Y").valid());
        assertTrue(CardInputValidator.validateActiveStatus("N").valid());

        var lowercase = CardInputValidator.validateActiveStatus("y");
        assertFalse(lowercase.valid());
        assertEquals(CardScreenConstants.MSG_STATUS_MUST_BE_YES_NO, lowercase.errorMessage());

        var other = CardInputValidator.validateActiveStatus("A");
        assertFalse(other.valid());
        assertEquals(CardScreenConstants.MSG_STATUS_MUST_BE_YES_NO, other.errorMessage());

        var blank = CardInputValidator.validateActiveStatus("");
        assertFalse(blank.valid());
        assertEquals(CardScreenConstants.MSG_STATUS_MUST_BE_YES_NO, blank.errorMessage());
    }

    @Test
    void validatesExpiryMonthAndYear() {
        var m1 = CardInputValidator.validateExpiryMonth("5");
        assertTrue(m1.valid());
        assertEquals("05", m1.normalizedValue());

        var m12 = CardInputValidator.validateExpiryMonth("12");
        assertTrue(m12.valid());
        assertEquals("12", m12.normalizedValue());

        assertFalse(CardInputValidator.validateExpiryMonth("00").valid());
        assertFalse(CardInputValidator.validateExpiryMonth("13").valid());
        assertFalse(CardInputValidator.validateExpiryMonth("AB").valid());
        assertEquals(CardScreenConstants.MSG_EXPIRY_MONTH_INVALID,
                CardInputValidator.validateExpiryMonth("13").errorMessage());

        assertTrue(CardInputValidator.validateExpiryYear("1950").valid());
        assertTrue(CardInputValidator.validateExpiryYear("2099").valid());
        assertFalse(CardInputValidator.validateExpiryYear("1949").valid());
        assertFalse(CardInputValidator.validateExpiryYear("2100").valid());
        assertFalse(CardInputValidator.validateExpiryYear("20AB").valid());
        assertEquals(CardScreenConstants.MSG_EXPIRY_YEAR_INVALID,
                CardInputValidator.validateExpiryYear("1949").errorMessage());
    }

    @Test
    void validatesLineActions() {
        var singleS = CardInputValidator.validateLineActions(List.of("", "S", ""), 3);
        assertTrue(singleS.valid());
        assertTrue(singleS.hasSelection());
        assertEquals(1, singleS.selectedIndex());
        assertEquals("S", singleS.selectedAction());

        var multiple = CardInputValidator.validateLineActions(List.of("S", "", "U"), 3);
        assertFalse(multiple.valid());
        assertEquals(CardScreenConstants.MSG_LIST_MORE_THAN_ONE_ACTION, multiple.errorMessage());
        assertEquals(List.of(0, 2), multiple.errorRowIndices());

        var invalid = CardInputValidator.validateLineActions(List.of("", "X", ""), 3);
        assertFalse(invalid.valid());
        assertEquals(CardScreenConstants.MSG_LIST_INVALID_ACTION_CODE, invalid.errorMessage());
        assertEquals(List.of(1), invalid.errorRowIndices());
    }
}
