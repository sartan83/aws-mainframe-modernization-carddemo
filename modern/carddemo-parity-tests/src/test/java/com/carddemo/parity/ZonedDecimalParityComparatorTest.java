package com.carddemo.parity;

import com.carddemo.parity.ZonedDecimalParityComparator.FieldDiff;
import com.carddemo.parity.ZonedDecimalParityComparator.FieldSpec;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZonedDecimalParityComparatorTest {

    @Test
    void parsesAllPositiveAndNegativeOverpunchCharacters() {
        assertEquals(0, new BigDecimal("100.00").compareTo(
                ZonedDecimalParityComparator.parseZonedDecimal("0000001000{", 2)));
        assertEquals(0, new BigDecimal("123.45").compareTo(
                ZonedDecimalParityComparator.parseZonedDecimal("0000001234E", 2)));
        assertEquals(0, new BigDecimal("999.99").compareTo(
                ZonedDecimalParityComparator.parseZonedDecimal("0000009999I", 2)));
        assertEquals(0, new BigDecimal("-100.00").compareTo(
                ZonedDecimalParityComparator.parseZonedDecimal("0000001000}", 2)));
        assertEquals(0, new BigDecimal("-123.45").compareTo(
                ZonedDecimalParityComparator.parseZonedDecimal("0000001234N", 2)));
        assertEquals(0, new BigDecimal("-999.99").compareTo(
                ZonedDecimalParityComparator.parseZonedDecimal("0000009999R", 2)));
        assertEquals(0, new BigDecimal("123.45").compareTo(
                ZonedDecimalParityComparator.parseZonedDecimal("00000012345", 2)));
        assertEquals(0, new BigDecimal("-123.45").compareTo(
                ZonedDecimalParityComparator.parseZonedDecimal("-00000012345", 2)));
    }

    @Test
    void comparesZosOverpunchAgainstPlainDigitsByNumericValue() {
        List<FieldSpec> schema = List.of(
                FieldSpec.text("acct_id", 0, 11),
                FieldSpec.numeric("curr_bal", 11, 11, 2),
                FieldSpec.numeric("credit_lim", 22, 11, 2)
        );
        String zosRecord = "000000000010000001234E0000050000{";
        String plainRecord = "000000000010000001234500000500000";

        List<FieldDiff> diffs = ZonedDecimalParityComparator.compareRecords(zosRecord, plainRecord, 1, schema);
        assertTrue(diffs.isEmpty(), "Expected numeric-by-value match, got: " + diffs);

        String mismatchRecord = "000000000010000001234N0000050000{";
        List<FieldDiff> mismatchDiffs = ZonedDecimalParityComparator.compareRecords(zosRecord, mismatchRecord, 1, schema);
        assertEquals(1, mismatchDiffs.size());
        assertEquals("curr_bal", mismatchDiffs.getFirst().fieldName());
    }

    @Test
    void rejectsEmptyOrMalformedNumericFields() {
        assertThrows(IllegalArgumentException.class,
                () -> ZonedDecimalParityComparator.parseZonedDecimal("   ", 2));
        assertThrows(IllegalArgumentException.class,
                () -> ZonedDecimalParityComparator.parseZonedDecimal("0000001234Z", 2));
    }
}
