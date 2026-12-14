package com.carddemo.common;

import com.carddemo.common.DateValidationService.DateFormatResult;
import com.carddemo.common.DateValidationService.DateValidationResult;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DateValidationServiceTest {

    private final DateValidationService service = new DateValidationService();

    @Test
    void validatesStandardYyyyMmDdDate() {
        DateValidationResult res = service.validateYyyyMmDd("2022-07-19");
        assertTrue(res.valid());
        assertEquals(0, res.returnCode());
        assertEquals("0000", res.severityCode());
        assertEquals("0000", res.messageNumber());
        assertEquals("Date is valid", res.resultText());
        assertEquals(LocalDate.of(2022, 7, 19), res.parsedDate());
        assertEquals(80, res.formattedMessage().length());
        assertTrue(res.formattedMessage().startsWith("0000Mesg Code: 0000 Date is valid"));
    }

    @Test
    void computesExactIbmLillianDate() {
        // 1582-10-15 is Lillian day 1 per IBM LE CEEDAYS specification
        DateValidationResult epoch = service.validateYyyyMmDd("1582-10-15");
        assertTrue(epoch.valid());
        assertEquals(1, epoch.lillianDate());

        // 1988-05-16 is a well-known IBM LE CEEDAYS example: Lillian day 148138
        DateValidationResult sample = service.validateYyyyMmDd("1988-05-16");
        assertTrue(sample.valid());
        assertEquals(148138, sample.lillianDate());
    }

    @Test
    void validatesLeapYearsAndRejectsInvalidFeb29() {
        assertTrue(service.isLeapYear(2000));
        assertTrue(service.isLeapYear(2024));
        assertFalse(service.isLeapYear(1900));
        assertFalse(service.isLeapYear(2023));

        assertTrue(service.validateYyyyMmDd("2024-02-29").valid());
        assertTrue(service.validateYyyyMmDd("2000-02-29").valid());

        DateValidationResult nonLeap = service.validateYyyyMmDd("2023-02-29");
        assertFalse(nonLeap.valid());
        assertEquals("0003", nonLeap.severityCode());
        assertEquals("2508", nonLeap.messageNumber());
        assertEquals("Datevalue error", nonLeap.resultText());

        DateValidationResult centuryNonLeap = service.validateYyyyMmDd("1900-02-29");
        assertFalse(centuryNonLeap.valid());
        assertEquals("2508", centuryNonLeap.messageNumber());
    }

    @Test
    void validatesMmDdYyAndCenturyWindow() {
        DateValidationResult res2022 = service.validateMmDdYy("07/19/22");
        assertTrue(res2022.valid());
        assertEquals(LocalDate.of(2022, 7, 19), res2022.parsedDate());

        DateValidationResult res1998 = service.validateMmDdYy("12/31/98");
        assertTrue(res1998.valid());
        assertEquals(LocalDate.of(1998, 12, 31), res1998.parsedDate());

        DateValidationResult invalidDay = service.validateMmDdYy("04/31/24");
        assertFalse(invalidDay.valid());
        assertEquals("2508", invalidDay.messageNumber());
    }

    @Test
    void returnsExactCeedaysErrorCodes() {
        DateValidationResult badMonth = service.validateYyyyMmDd("2022-13-01");
        assertFalse(badMonth.valid());
        assertEquals("2517", badMonth.messageNumber());
        assertEquals("Invalid month", badMonth.resultText());

        DateValidationResult yearZero = service.validateYyyyMmDd("0000-01-01");
        assertFalse(yearZero.valid());
        assertEquals("2521", yearZero.messageNumber());
        assertEquals("YearInEra is 0", yearZero.resultText());

        DateValidationResult beforeGregorian = service.validateYyyyMmDd("1582-10-14");
        assertFalse(beforeGregorian.valid());
        assertTrue(beforeGregorian.isUnsupportedRange());
        assertEquals("2513", beforeGregorian.messageNumber());
        assertEquals("Unsupp. Range", beforeGregorian.resultText());

        DateValidationResult insufficient = service.validateYyyyMmDd("2022-07");
        assertFalse(insufficient.valid());
        assertEquals("2507", insufficient.messageNumber());
        assertEquals("Insufficient", insufficient.resultText());

        DateValidationResult nonNumeric = service.validateYyyyMmDd("2022-AB-01");
        assertFalse(nonNumeric.valid());
        assertEquals("2520", nonNumeric.messageNumber());
        assertEquals("Nonnumeric data", nonNumeric.resultText());

        DateValidationResult badSeparator = service.validateYyyyMmDd("2022/07/19");
        assertFalse(badSeparator.valid());
        assertEquals("2520", badSeparator.messageNumber());

        DateValidationResult badMask = service.validateDate("2022-07-19", "INVALID");
        assertFalse(badMask.valid());
        assertEquals("2518", badMask.messageNumber());
        assertEquals("Bad Pic String", badMask.resultText());
        assertNull(badMask.parsedDate());
    }

    @Test
    void portsCobdatftFormatConversions() {
        // CBACT01C call: inputType='2' (YYYY-MM-DD), outputType='2' (YYYYMMDD)
        DateFormatResult toCompact = service.formatDate(
                DateValidationService.CODATECN_IN_YYYY_MM_DD,
                "2022-07-19",
                DateValidationService.CODATECN_OUT_YYYYMMDD);
        assertTrue(toCompact.valid());
        assertEquals("20220719", toCompact.outputDate());
        assertEquals("", toCompact.errorMessage());

        // Reverse: inputType='1' (YYYYMMDD), outputType='1' (YYYY-MM-DD)
        DateFormatResult toIso = service.formatDate(
                DateValidationService.CODATECN_IN_YYYYMMDD,
                "20220719",
                DateValidationService.CODATECN_OUT_YYYY_MM_DD);
        assertTrue(toIso.valid());
        assertEquals("2022-07-19", toIso.outputDate());
        assertEquals("", toIso.errorMessage());

        // Error cases matching COBDATFT.asm GOTOERR
        DateFormatResult hyphenInCompact = service.formatDate("1", "2022-07-19", "1");
        assertFalse(hyphenInCompact.valid());
        assertEquals("INVALID INPUT", hyphenInCompact.errorMessage());

        DateFormatResult mismatchedOut = service.formatDate("2", "2022-07-19", "1");
        assertFalse(mismatchedOut.valid());
        assertEquals("INVALID INPUT", mismatchedOut.errorMessage());

        DateFormatResult unknownType = service.formatDate("9", "20220719", "1");
        assertFalse(unknownType.valid());
        assertEquals("INVALID INPUT", unknownType.errorMessage());
    }

    @Test
    void formatsCsdat01yDisplayStrings() {
        assertEquals("07/19/22", service.formatMmDdYy(LocalDate.of(2022, 7, 19)));
        assertEquals("23:15:58", service.formatHhMmSs(LocalTime.of(23, 15, 58)));
        assertEquals("2022-07-19", service.formatYyyyMmDd(LocalDate.of(2022, 7, 19)));
        assertEquals("20220719", service.formatYyyyMmDdCompact(LocalDate.of(2022, 7, 19)));
        assertEquals("2022-07-19 23:15:58.123456",
                service.formatTimestamp(LocalDateTime.of(2022, 7, 19, 23, 15, 58, 123_456_000)));
    }
}
