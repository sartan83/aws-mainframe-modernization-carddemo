package com.carddemo.online.auth.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class MenuOptionParserTest {

    @Test
    void parsesValidSingleAndTwoDigitOptionsIncludingWhitespaceAndLeadingZeros() {
        assertThat(MenuOptionParser.parse("1", 11)).hasValue(1);
        assertThat(MenuOptionParser.parse("01", 11)).hasValue(1);
        assertThat(MenuOptionParser.parse(" 2 ", 11)).hasValue(2);
        assertThat(MenuOptionParser.parse("11", 11)).hasValue(11);
        assertThat(MenuOptionParser.parse("6", 6)).hasValue(6);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "0", "00", "-1", "+1", "12", "99", "AB", "1A", "101", "1.0"})
    void rejectsInvalidNonNumericOutOfRangeAndOverlengthOptions(String raw) {
        assertThat(MenuOptionParser.parse(raw, 11)).isEmpty();
    }

    @Test
    void rejectsNullInput() {
        assertThat(MenuOptionParser.parse(null, 11)).isEmpty();
    }
}
