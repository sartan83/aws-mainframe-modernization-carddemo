package com.carddemo.online.accounts.validation;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.DateValidationService;
import com.carddemo.common.DateValidationService.DateValidationResult;
import com.carddemo.common.ScreenFieldError;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * COBOL-faithful field validation service porting edit routines from
 * {@code COACTVWC.cbl}, {@code COACTUPC.cbl}, {@code CSUTLDPY.cpy}, and {@code CSLKPCDY.cpy}.
 */
@Service
public class AccountValidationService {

    public static final int FICO_MIN = 300;
    public static final int FICO_MAX = 850;
    public static final BigDecimal MAX_SIGNED_AMOUNT = new BigDecimal("9999999999.99");

    private static final Pattern ALL_DIGITS = Pattern.compile("^[0-9]+$");
    private static final Pattern ALPHA_AND_SPACES = Pattern.compile("^[A-Za-z ]+$");
    private static final Pattern CURRENCY_PATTERN = Pattern.compile("^[+-]?\\$?[0-9,]+(\\.[0-9]{1,2})?$|^[+-]?\\$?\\.[0-9]{1,2}$");

    private static final Set<Integer> MONTHS_WITH_31_DAYS = Set.of(1, 3, 5, 7, 8, 10, 12);

    private final DateValidationService dateValidationService;
    private final CardDemoClock clock;

    public AccountValidationService(DateValidationService dateValidationService, CardDemoClock clock) {
        this.dateValidationService = dateValidationService;
        this.clock = clock;
    }

    /**
     * Result of validating a single field or composite value.
     */
    public record FieldValidationResult<T>(boolean valid, T value, String errorMessage, String errorCode) {

        public static <T> FieldValidationResult<T> ok(T value) {
            return new FieldValidationResult<>(true, value, null, null);
        }

        public static <T> FieldValidationResult<T> error(String errorMessage, String errorCode) {
            return new FieldValidationResult<>(false, null, errorMessage, errorCode);
        }

        public Optional<ScreenFieldError> toFieldError(String fieldName) {
            return valid ? Optional.empty() : Optional.of(new ScreenFieldError(fieldName, errorMessage, errorCode));
        }
    }

    /**
     * Validates an 11-digit non-zero account ID per {@code COACTVWC} {@code 2210-EDIT-ACCOUNT}.
     */
    public FieldValidationResult<Long> validateAccountIdForView(String rawAcctId) {
        String trimmed = safeTrim(rawAcctId);
        if (trimmed.isEmpty() || "*".equals(trimmed)) {
            return FieldValidationResult.error("Account number not provided", "ACCT_NOT_PROVIDED");
        }
        if (trimmed.length() != 11 || !ALL_DIGITS.matcher(trimmed).matches() || isAllZeros(trimmed)) {
            return FieldValidationResult.error("Account Filter must be a non-zero 11 digit number", "ACCT_INVALID");
        }
        return FieldValidationResult.ok(Long.parseLong(trimmed));
    }

    /**
     * Validates an 11-digit non-zero account ID per {@code COACTUPC} {@code 1210-EDIT-ACCOUNT}.
     */
    public FieldValidationResult<Long> validateAccountIdForUpdate(String rawAcctId) {
        String trimmed = safeTrim(rawAcctId);
        if (trimmed.isEmpty() || "*".equals(trimmed)) {
            return FieldValidationResult.error("Account number not provided", "ACCT_NOT_PROVIDED");
        }
        if (trimmed.length() != 11 || !ALL_DIGITS.matcher(trimmed).matches() || isAllZeros(trimmed)) {
            return FieldValidationResult.error("Account Number if supplied must be a 11 digit Non-Zero Number", "ACCT_INVALID");
        }
        return FieldValidationResult.ok(Long.parseLong(trimmed));
    }

    /**
     * Validates a mandatory field ({@code 1215-EDIT-MANDATORY}).
     */
    public FieldValidationResult<String> validateMandatory(String rawValue, String fieldLabel, int maxLength) {
        String trimmed = safeTrim(rawValue);
        if (trimmed.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + " must be supplied.", "MANDATORY");
        }
        if (trimmed.length() > maxLength) {
            return FieldValidationResult.error(fieldLabel + " must not exceed " + maxLength + " characters.", "MAX_LENGTH");
        }
        return FieldValidationResult.ok(trimmed);
    }

    /**
     * Validates an optional text field with max length check.
     */
    public FieldValidationResult<String> validateOptionalText(String rawValue, String fieldLabel, int maxLength) {
        String trimmed = safeTrim(rawValue);
        if (trimmed.length() > maxLength) {
            return FieldValidationResult.error(fieldLabel + " must not exceed " + maxLength + " characters.", "MAX_LENGTH");
        }
        return FieldValidationResult.ok(trimmed);
    }

    /**
     * Validates a mandatory Y/N indicator ({@code 1220-EDIT-YESNO}).
     */
    public FieldValidationResult<String> validateYesNo(String rawValue, String fieldLabel) {
        String trimmed = safeTrim(rawValue);
        if (trimmed.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + " must be supplied.", "MANDATORY");
        }
        if (!"Y".equals(trimmed) && !"N".equals(trimmed)) {
            return FieldValidationResult.error(fieldLabel + " must be Y or N.", "INVALID_YESNO");
        }
        return FieldValidationResult.ok(trimmed);
    }

    /**
     * Validates a mandatory alphabetic + space field ({@code 1225-EDIT-ALPHA-REQD}).
     */
    public FieldValidationResult<String> validateAlphaRequired(String rawValue, String fieldLabel, int maxLength) {
        String trimmed = safeTrim(rawValue);
        if (trimmed.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + " must be supplied.", "MANDATORY");
        }
        if (trimmed.length() > maxLength) {
            return FieldValidationResult.error(fieldLabel + " must not exceed " + maxLength + " characters.", "MAX_LENGTH");
        }
        if (!ALPHA_AND_SPACES.matcher(trimmed).matches()) {
            return FieldValidationResult.error(fieldLabel + " can have alphabets only.", "INVALID_ALPHA");
        }
        return FieldValidationResult.ok(trimmed);
    }

    /**
     * Validates an optional alphabetic + space field ({@code 1235-EDIT-ALPHA-OPT}).
     */
    public FieldValidationResult<String> validateAlphaOptional(String rawValue, String fieldLabel, int maxLength) {
        String trimmed = safeTrim(rawValue);
        if (trimmed.isEmpty()) {
            return FieldValidationResult.ok("");
        }
        if (trimmed.length() > maxLength) {
            return FieldValidationResult.error(fieldLabel + " must not exceed " + maxLength + " characters.", "MAX_LENGTH");
        }
        if (!ALPHA_AND_SPACES.matcher(trimmed).matches()) {
            return FieldValidationResult.error(fieldLabel + " can have alphabets only.", "INVALID_ALPHA");
        }
        return FieldValidationResult.ok(trimmed);
    }

    /**
     * Validates a mandatory fixed-length non-zero numeric string ({@code 1245-EDIT-NUM-REQD}).
     */
    public FieldValidationResult<String> validateNumericRequired(String rawValue, String fieldLabel, int expectedLength) {
        String trimmed = safeTrim(rawValue);
        if (trimmed.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + " must be supplied.", "MANDATORY");
        }
        if (trimmed.length() != expectedLength || !ALL_DIGITS.matcher(trimmed).matches()) {
            return FieldValidationResult.error(fieldLabel + " must be all numeric.", "INVALID_NUMERIC");
        }
        if (isAllZeros(trimmed)) {
            return FieldValidationResult.error(fieldLabel + " must not be zero.", "ZERO_NOT_ALLOWED");
        }
        return FieldValidationResult.ok(trimmed);
    }

    /**
     * Validates a signed currency amount ({@code 1250-EDIT-SIGNED-9V2}, COBOL {@code PIC S9(10)V99}).
     */
    public FieldValidationResult<BigDecimal> validateSignedAmount(String rawValue, String fieldLabel) {
        String trimmed = safeTrim(rawValue);
        if (trimmed.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + " must be supplied.", "MANDATORY");
        }
        if (!CURRENCY_PATTERN.matcher(trimmed).matches()) {
            return FieldValidationResult.error(fieldLabel + " is not valid", "INVALID_AMOUNT");
        }
        String normalized = trimmed.replace("$", "").replace(",", "");
        try {
            BigDecimal parsed = new BigDecimal(normalized).setScale(2, RoundingMode.UNNECESSARY);
            if (parsed.abs().compareTo(MAX_SIGNED_AMOUNT) > 0) {
                return FieldValidationResult.error(fieldLabel + " is not valid", "AMOUNT_OVERFLOW");
            }
            return FieldValidationResult.ok(parsed);
        } catch (NumberFormatException | ArithmeticException ex) {
            return FieldValidationResult.error(fieldLabel + " is not valid", "INVALID_AMOUNT");
        }
    }

    /**
     * Validates a date given split YYYY, MM, DD parts per {@code CSUTLDPY.cpy} ({@code EDIT-DATE-CCYYMMDD}),
     * delegating final calendar/Lillian validation to {@link DateValidationService}.
     */
    public FieldValidationResult<LocalDate> validateDateParts(
            String rawYear,
            String rawMonth,
            String rawDay,
            String fieldLabel,
            boolean disallowFuture) {
        String year = safeTrim(rawYear);
        String month = safeTrim(rawMonth);
        String day = safeTrim(rawDay);

        // Year validation (EDIT-YEAR-CCYY)
        if (year.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + " : Year must be supplied.", "DATE_YEAR_MISSING");
        }
        if (year.length() != 4 || !ALL_DIGITS.matcher(year).matches()) {
            return FieldValidationResult.error(fieldLabel + " must be 4 digit number.", "DATE_YEAR_INVALID");
        }
        int century = Integer.parseInt(year.substring(0, 2));
        if (century != 19 && century != 20) {
            return FieldValidationResult.error(fieldLabel + " : Century is not valid.", "DATE_CENTURY_INVALID");
        }

        // Month validation (EDIT-MONTH)
        if (month.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + " : Month must be supplied.", "DATE_MONTH_MISSING");
        }
        if (!ALL_DIGITS.matcher(month).matches() || month.length() > 2) {
            return FieldValidationResult.error(fieldLabel + ": Month must be a number between 1 and 12.", "DATE_MONTH_INVALID");
        }
        int monthVal = Integer.parseInt(month);
        if (monthVal < 1 || monthVal > 12) {
            return FieldValidationResult.error(fieldLabel + ": Month must be a number between 1 and 12.", "DATE_MONTH_INVALID");
        }

        // Day validation (EDIT-DAY)
        if (day.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + " : Day must be supplied.", "DATE_DAY_MISSING");
        }
        if (!ALL_DIGITS.matcher(day).matches() || day.length() > 2) {
            return FieldValidationResult.error(fieldLabel + ":day must be a number between 1 and 31.", "DATE_DAY_INVALID");
        }
        int dayVal = Integer.parseInt(day);
        if (dayVal < 1 || dayVal > 31) {
            return FieldValidationResult.error(fieldLabel + ":day must be a number between 1 and 31.", "DATE_DAY_INVALID");
        }

        // Day/Month/Leap-year checks (EDIT-DAY-MONTH-YEAR)
        int yearVal = Integer.parseInt(year);
        if (dayVal == 31 && !MONTHS_WITH_31_DAYS.contains(monthVal)) {
            return FieldValidationResult.error(fieldLabel + ":Cannot have 31 days in this month.", "DATE_INVALID_DAY");
        }
        if (dayVal == 30 && monthVal == 2) {
            return FieldValidationResult.error(fieldLabel + ":Cannot have 30 days in this month.", "DATE_INVALID_DAY");
        }
        if (dayVal == 29 && monthVal == 2 && !isLeapYear(yearVal)) {
            return FieldValidationResult.error(fieldLabel + ":Not a leap year.Cannot have 29 days in this month.", "DATE_NOT_LEAP_YEAR");
        }

        // Delegate to CSUTLDTC equivalent (DateValidationService)
        String compactDate = String.format(Locale.ROOT, "%04d%02d%02d", yearVal, monthVal, dayVal);
        DateValidationResult leResult = dateValidationService.validateDate(compactDate, "YYYYMMDD");
        if (!leResult.valid() || leResult.parsedDate() == null) {
            return FieldValidationResult.error(
                    fieldLabel + " validation error Sev code: " + leResult.severityCode()
                            + " Message code: " + leResult.messageNumber(),
                    "DATE_LE_ERROR");
        }

        LocalDate parsed = leResult.parsedDate();
        if (disallowFuture && !parsed.isBefore(clock.today())) {
            return FieldValidationResult.error(fieldLabel + ":cannot be in the future", "DATE_IN_FUTURE");
        }
        return FieldValidationResult.ok(parsed);
    }

    /**
     * Validates a {@code YYYY-MM-DD} date string using the same {@link #validateDateParts} rules.
     */
    public FieldValidationResult<LocalDate> validateIsoDate(String rawIsoDate, String fieldLabel, boolean disallowFuture) {
        String trimmed = safeTrim(rawIsoDate);
        if (trimmed.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + " : Year must be supplied.", "DATE_YEAR_MISSING");
        }
        String[] parts = trimmed.split("-", -1);
        if (parts.length != 3) {
            DateValidationResult leResult = dateValidationService.validateYyyyMmDd(trimmed);
            return FieldValidationResult.error(
                    fieldLabel + " validation error Sev code: " + leResult.severityCode()
                            + " Message code: " + leResult.messageNumber(),
                    "DATE_FORMAT_INVALID");
        }
        return validateDateParts(parts[0], parts[1], parts[2], fieldLabel, disallowFuture);
    }

    /**
     * Validates US SSN split into 3-2-4 segments per {@code COACTUPC} {@code 1265-EDIT-US-SSN}.
     * Returns the 9-digit SSN string value for {@code custdat.ssn}.
     */
    public FieldValidationResult<String> validateSsn(String rawPart1, String rawPart2, String rawPart3) {
        FieldValidationResult<String> p1 = validateNumericRequired(rawPart1, "SSN Part 1", 3);
        if (!p1.valid()) {
            return FieldValidationResult.error(p1.errorMessage(), p1.errorCode());
        }
        int p1Num = Integer.parseInt(p1.value());
        if (p1Num == 0 || p1Num == 666 || (p1Num >= 900 && p1Num <= 999)) {
            return FieldValidationResult.error(
                    "SSN: First 3 chars: should not be 000, 666, or between 900 and 999",
                    "SSN_INVALID_PREFIX");
        }

        FieldValidationResult<String> p2 = validateNumericRequired(rawPart2, "SSN Part 2", 2);
        if (!p2.valid()) {
            return FieldValidationResult.error(p2.errorMessage(), p2.errorCode());
        }

        FieldValidationResult<String> p3 = validateNumericRequired(rawPart3, "SSN Part 3", 4);
        if (!p3.valid()) {
            return FieldValidationResult.error(p3.errorMessage(), p3.errorCode());
        }

        return FieldValidationResult.ok(p1.value() + p2.value() + p3.value());
    }

    /**
     * Validates US State code per {@code COACTUPC} {@code 1270-EDIT-US-STATE-CD}.
     */
    public FieldValidationResult<String> validateUsState(String rawState) {
        FieldValidationResult<String> alpha = validateAlphaRequired(rawState, "State", 2);
        if (!alpha.valid()) {
            return alpha;
        }
        String upper = alpha.value().toUpperCase(Locale.ROOT);
        if (upper.length() != 2 || !AccountValidationLookups.VALID_US_STATE_CODES.contains(upper)) {
            return FieldValidationResult.error("State: is not a valid state code", "INVALID_STATE");
        }
        return FieldValidationResult.ok(upper);
    }

    /**
     * Validates US ZIP code (5-digit non-zero numeric) per {@code COACTUPC} {@code 1245-EDIT-NUM-REQD}.
     */
    public FieldValidationResult<String> validateUsZip(String rawZip) {
        return validateNumericRequired(rawZip, "Zip", 5);
    }

    /**
     * Cross-validates US state code + first 2 digits of ZIP code per {@code COACTUPC} {@code 1280-EDIT-US-STATE-ZIP-CD}.
     */
    public FieldValidationResult<String> validateStateZipCombination(String validState, String validZip) {
        String combo = validState.toUpperCase(Locale.ROOT) + validZip.substring(0, 2);
        if (!AccountValidationLookups.VALID_US_STATE_ZIP2_COMBOS.contains(combo)) {
            return FieldValidationResult.error("Invalid zip code for state", "INVALID_STATE_ZIP");
        }
        return FieldValidationResult.ok(validZip);
    }

    /**
     * Validates FICO score (3-digit numeric between 300 and 850) per {@code COACTUPC} {@code 1275-EDIT-FICO-SCORE}.
     */
    public FieldValidationResult<Integer> validateFicoScore(String rawFico) {
        FieldValidationResult<String> numeric = validateNumericRequired(rawFico, "FICO Score", 3);
        if (!numeric.valid()) {
            return FieldValidationResult.error(numeric.errorMessage(), numeric.errorCode());
        }
        int score = Integer.parseInt(numeric.value());
        if (score < FICO_MIN || score > FICO_MAX) {
            return FieldValidationResult.error("FICO Score: should be between 300 and 850", "FICO_OUT_OF_RANGE");
        }
        return FieldValidationResult.ok(score);
    }

    /**
     * Validates optional North American phone number split into (AAA) BBB-CCCC per {@code COACTUPC} {@code 1260-EDIT-US-PHONE-NUM}.
     * Returns {@code ""} when all three segments are blank, or formatted {@code "(AAA)BBB-CCCC"} when valid.
     */
    public FieldValidationResult<String> validateUsPhone(
            String rawArea,
            String rawPrefix,
            String rawLine,
            String fieldLabel) {
        String area = safeTrim(rawArea);
        String prefix = safeTrim(rawPrefix);
        String line = safeTrim(rawLine);

        if (area.isEmpty() && prefix.isEmpty() && line.isEmpty()) {
            return FieldValidationResult.ok("");
        }

        // Area code checks
        if (area.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + ": Area code must be supplied.", "PHONE_AREA_MISSING");
        }
        if (area.length() != 3 || !ALL_DIGITS.matcher(area).matches()) {
            return FieldValidationResult.error(fieldLabel + ": Area code must be A 3 digit number", "PHONE_AREA_INVALID");
        }
        if (isAllZeros(area)) {
            return FieldValidationResult.error(fieldLabel + ": Area code cannot be zero", "PHONE_AREA_ZERO");
        }
        if (!AccountValidationLookups.VALID_GENERAL_PURPOSE_AREA_CODES.contains(area)) {
            return FieldValidationResult.error(
                    fieldLabel + ": Not valid North America general purpose area code",
                    "PHONE_AREA_UNKNOWN");
        }

        // Prefix checks
        if (prefix.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + ": Prefix code must be supplied.", "PHONE_PREFIX_MISSING");
        }
        if (prefix.length() != 3 || !ALL_DIGITS.matcher(prefix).matches()) {
            return FieldValidationResult.error(fieldLabel + ": Prefix code must be A 3 digit number", "PHONE_PREFIX_INVALID");
        }
        if (isAllZeros(prefix)) {
            return FieldValidationResult.error(fieldLabel + ": Prefix code cannot be zero", "PHONE_PREFIX_ZERO");
        }

        // Line number checks
        if (line.isEmpty()) {
            return FieldValidationResult.error(fieldLabel + ": Line number code must be supplied.", "PHONE_LINE_MISSING");
        }
        if (line.length() != 4 || !ALL_DIGITS.matcher(line).matches()) {
            return FieldValidationResult.error(fieldLabel + ": Line number code must be A 4 digit number", "PHONE_LINE_INVALID");
        }
        if (isAllZeros(line)) {
            return FieldValidationResult.error(fieldLabel + ": Line number code cannot be zero", "PHONE_LINE_ZERO");
        }

        return FieldValidationResult.ok("(" + area + ")" + prefix + "-" + line);
    }

    /**
     * Parses a formatted phone string like {@code "(212)555-0199"} into its 3 segments {@code [area, prefix, line]}.
     */
    public static String[] splitPhone(String formattedPhone) {
        String trimmed = safeTrim(formattedPhone);
        if (trimmed.isEmpty()) {
            return new String[]{"", "", ""};
        }
        if (trimmed.length() >= 13 && trimmed.charAt(0) == '(' && trimmed.charAt(4) == ')' && trimmed.charAt(8) == '-') {
            return new String[]{
                    trimmed.substring(1, 4).trim(),
                    trimmed.substring(5, 8).trim(),
                    trimmed.substring(9, 13).trim()
            };
        }
        String digits = trimmed.replaceAll("[^0-9]", "");
        if (digits.length() == 10) {
            return new String[]{digits.substring(0, 3), digits.substring(3, 6), digits.substring(6, 10)};
        }
        return new String[]{trimmed, "", ""};
    }

    /**
     * Splits a 9-digit SSN string into {@code [part1(3), part2(2), part3(4)]}.
     */
    public static String[] splitSsn(String ssn) {
        String trimmed = safeTrim(ssn).replace("-", "");
        if (trimmed.isEmpty()) {
            return new String[]{"", "", ""};
        }
        if (trimmed.length() == 9) {
            return new String[]{trimmed.substring(0, 3), trimmed.substring(3, 5), trimmed.substring(5, 9)};
        }
        return new String[]{trimmed, "", ""};
    }

    /**
     * Formats a 9-digit SSN string as {@code XXX-XX-XXXX} matching {@code COACTVW}.
     */
    public static String formatSsn(String ssn) {
        String[] parts = splitSsn(ssn);
        if (parts[0].isEmpty()) {
            return "";
        }
        if (parts[1].isEmpty() && parts[2].isEmpty()) {
            return parts[0];
        }
        return parts[0] + "-" + parts[1] + "-" + parts[2];
    }

    /**
     * Splits a {@code YYYY-MM-DD} date string into {@code [year, month, day]}.
     */
    public static String[] splitIsoDate(String isoDate) {
        String trimmed = safeTrim(isoDate);
        if (trimmed.isEmpty()) {
            return new String[]{"", "", ""};
        }
        String[] parts = trimmed.split("-", -1);
        if (parts.length == 3) {
            return new String[]{parts[0].trim(), parts[1].trim(), parts[2].trim()};
        }
        return new String[]{trimmed, "", ""};
    }

    /**
     * Formats a {@link LocalDate} as {@code YYYY-MM-DD} for {@code acctdat}/{@code custdat} storage.
     */
    public static String formatIsoDate(LocalDate date) {
        return date == null ? "" : String.format(Locale.ROOT, "%04d-%02d-%02d",
                date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }

    /**
     * Formats an 11-digit account ID with leading zeros.
     */
    public static String formatAcctId(Long acctId) {
        return acctId == null ? "" : String.format(Locale.ROOT, "%011d", acctId);
    }

    /**
     * Formats a 9-digit customer ID with leading zeros.
     */
    public static String formatCustId(Long custId) {
        return custId == null ? "" : String.format(Locale.ROOT, "%09d", custId);
    }

    /**
     * Formats a signed currency amount matching COBOL {@code +ZZZ,ZZZ,ZZZ.99}.
     */
    public static String formatSignedAmount(BigDecimal amount) {
        if (amount == null) {
            return "";
        }
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.US);
        DecimalFormat df = new DecimalFormat("+#,##0.00;-#,##0.00", symbols);
        return df.format(amount.setScale(2, RoundingMode.HALF_UP));
    }

    /**
     * Collects the first error message from a list of field errors, mirroring COBOL's
     * {@code WS-RETURN-MSG-OFF} guard that surfaces the first edit failure.
     */
    public static String firstErrorMessage(List<ScreenFieldError> errors) {
        return (errors == null || errors.isEmpty()) ? "" : errors.get(0).message();
    }

    private static boolean isLeapYear(int year) {
        return (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0);
    }

    private static boolean isAllZeros(String digits) {
        for (int i = 0; i < digits.length(); i++) {
            if (digits.charAt(i) != '0') {
                return false;
            }
        }
        return true;
    }

    public static String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }
}
