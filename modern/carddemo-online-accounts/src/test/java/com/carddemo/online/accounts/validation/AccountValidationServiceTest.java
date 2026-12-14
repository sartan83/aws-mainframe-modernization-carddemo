package com.carddemo.online.accounts.validation;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.DateValidationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class AccountValidationServiceTest {

    private AccountValidationService service;

    @BeforeEach
    void setUp() {
        CardDemoClock fixedClock = CardDemoClock.fixed(LocalDateTime.of(2026, 5, 10, 12, 0), ZoneOffset.UTC);
        service = new AccountValidationService(new DateValidationService(), fixedClock);
    }

    @Test
    void validateAccountIdRejectsBlankZeroShortAndNonNumeric() {
        assertThat(service.validateAccountIdForView("").valid()).isFalse();
        assertThat(service.validateAccountIdForView("*").errorMessage()).isEqualTo("Account number not provided");
        assertThat(service.validateAccountIdForView("00000000000").valid()).isFalse();
        assertThat(service.validateAccountIdForView("12345").valid()).isFalse();
        assertThat(service.validateAccountIdForView("1234567890A").valid()).isFalse();

        var valid = service.validateAccountIdForView("00000000001");
        assertThat(valid.valid()).isTrue();
        assertThat(valid.value()).isEqualTo(1L);

        assertThat(service.validateAccountIdForUpdate("00000000000").errorMessage())
                .isEqualTo("Account Number if supplied must be a 11 digit Non-Zero Number");
    }

    @Test
    void validateSignedAmountParsesFormattedCurrencyAndRejectsInvalid() {
        var pos = service.validateSignedAmount("+5,000.00", "Credit Limit");
        assertThat(pos.valid()).isTrue();
        assertThat(pos.value()).isEqualByComparingTo(new BigDecimal("5000.00"));

        var neg = service.validateSignedAmount("-123.45", "Current Balance");
        assertThat(neg.valid()).isTrue();
        assertThat(neg.value()).isEqualByComparingTo(new BigDecimal("-123.45"));

        assertThat(service.validateSignedAmount("", "Credit Limit").errorMessage())
                .isEqualTo("Credit Limit must be supplied.");
        assertThat(service.validateSignedAmount("12.345", "Credit Limit").valid()).isFalse();
        assertThat(service.validateSignedAmount("ABC", "Credit Limit").errorMessage())
                .isEqualTo("Credit Limit is not valid");
    }

    @Test
    void validateDatePartsEnforcesCenturyLeapYearAndDobFutureCheck() {
        var leap = service.validateDateParts("2024", "02", "29", "Open Date", false);
        assertThat(leap.valid()).isTrue();
        assertThat(leap.value()).isEqualTo(LocalDate.of(2024, 2, 29));

        var nonLeap = service.validateDateParts("2023", "02", "29", "Open Date", false);
        assertThat(nonLeap.valid()).isFalse();
        assertThat(nonLeap.errorMessage()).contains("Not a leap year");

        var badCentury = service.validateDateParts("1899", "01", "01", "Open Date", false);
        assertThat(badCentury.valid()).isFalse();
        assertThat(badCentury.errorMessage()).contains("Century is not valid");

        var april31 = service.validateDateParts("2025", "04", "31", "Open Date", false);
        assertThat(april31.valid()).isFalse();
        assertThat(april31.errorMessage()).contains("Cannot have 31 days");

        var futureDob = service.validateDateParts("2026", "05", "11", "Date of Birth", true);
        assertThat(futureDob.valid()).isFalse();
        assertThat(futureDob.errorMessage()).isEqualTo("Date of Birth:cannot be in the future");

        var validDob = service.validateDateParts("1985", "07", "20", "Date of Birth", true);
        assertThat(validDob.valid()).isTrue();
    }

    @Test
    void validateSsnRejectsForbiddenFirstThreeDigitsAndZeros() {
        assertThat(service.validateSsn("000", "45", "6789").valid()).isFalse();
        assertThat(service.validateSsn("666", "45", "6789").errorMessage())
                .isEqualTo("SSN: First 3 chars: should not be 000, 666, or between 900 and 999");
        assertThat(service.validateSsn("900", "45", "6789").valid()).isFalse();
        assertThat(service.validateSsn("999", "45", "6789").valid()).isFalse();
        assertThat(service.validateSsn("123", "00", "6789").valid()).isFalse();
        assertThat(service.validateSsn("123", "45", "0000").valid()).isFalse();

        var ok = service.validateSsn("123", "45", "6789");
        assertThat(ok.valid()).isTrue();
        assertThat(ok.value()).isEqualTo("123456789");
    }

    @Test
    void validateUsPhoneAllowsAllBlankAndValidatesAreaCodePrefixLine() {
        var blank = service.validateUsPhone("", "", "", "Phone Number 2");
        assertThat(blank.valid()).isTrue();
        assertThat(blank.value()).isEmpty();

        var valid = service.validateUsPhone("212", "555", "0199", "Phone Number 1");
        assertThat(valid.valid()).isTrue();
        assertThat(valid.value()).isEqualTo("(212)555-0199");

        var badArea = service.validateUsPhone("999", "555", "0199", "Phone Number 1");
        assertThat(badArea.valid()).isFalse();
        assertThat(badArea.errorMessage()).contains("Not valid North America general purpose area code");

        var zeroPrefix = service.validateUsPhone("212", "000", "0199", "Phone Number 1");
        assertThat(zeroPrefix.valid()).isFalse();
        assertThat(zeroPrefix.errorMessage()).contains("Prefix code cannot be zero");

        var zeroLine = service.validateUsPhone("212", "555", "0000", "Phone Number 1");
        assertThat(zeroLine.valid()).isFalse();
        assertThat(zeroLine.errorMessage()).contains("Line number code cannot be zero");
    }

    @Test
    void validateStateZipAndFicoRules() {
        assertThat(service.validateUsState("NY").valid()).isTrue();
        assertThat(service.validateUsState("ZZ").errorMessage()).isEqualTo("State: is not a valid state code");

        assertThat(service.validateStateZipCombination("NY", "10001").valid()).isTrue();
        assertThat(service.validateStateZipCombination("CA", "10001").errorMessage())
                .isEqualTo("Invalid zip code for state");

        assertThat(service.validateFicoScore("300").valid()).isTrue();
        assertThat(service.validateFicoScore("850").valid()).isTrue();
        assertThat(service.validateFicoScore("299").errorMessage()).isEqualTo("FICO Score: should be between 300 and 850");
        assertThat(service.validateFicoScore("851").errorMessage()).isEqualTo("FICO Score: should be between 300 and 850");
    }

    @Test
    void validateYesNoAndAlphaFields() {
        assertThat(service.validateYesNo("Y", "Account Status").valid()).isTrue();
        assertThat(service.validateYesNo("N", "Account Status").valid()).isTrue();
        assertThat(service.validateYesNo("X", "Account Status").errorMessage()).isEqualTo("Account Status must be Y or N.");

        assertThat(service.validateAlphaRequired("Jane Marie", "First Name", 25).valid()).isTrue();
        assertThat(service.validateAlphaRequired("Jane1", "First Name", 25).errorMessage())
                .isEqualTo("First Name can have alphabets only.");
        assertThat(service.validateAlphaOptional("", "Middle Name", 25).valid()).isTrue();
    }
}
