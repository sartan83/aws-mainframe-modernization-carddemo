package com.carddemo.common;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Year;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Exact port of CardDemo date utilities:
 * <ul>
 *   <li>{@code CSUTLDTC.cbl} (IBM LE {@code CEEDAYS} date validation, severity/message codes,
 *       Lillian date calculation, and 80-char {@code WS-MESSAGE} formatting)</li>
 *   <li>{@code COBDATFT.asm} / {@code CODATECN.cpy} ({@code YYYYMMDD} &lt;-&gt; {@code YYYY-MM-DD} conversion)</li>
 *   <li>{@code CSDAT01Y.cpy} display formatting helpers</li>
 * </ul>
 */
@Service
public class DateValidationService {

    // CEEDAYS feedback message numbers from CSUTLDTC.cbl (hex 0x09CB..0x09D9)
    public static final int SEVERITY_OK = 0;
    public static final int SEVERITY_ERROR = 3;

    public static final int MSG_VALID = 0;
    public static final int MSG_INSUFFICIENT_DATA = 2507;   // X'09CB'
    public static final int MSG_BAD_DATE_VALUE = 2508;      // X'09CC'
    public static final int MSG_INVALID_ERA = 2509;         // X'09CD'
    public static final int MSG_UNSUPP_RANGE = 2513;        // X'09D1'
    public static final int MSG_INVALID_MONTH = 2517;       // X'09D5'
    public static final int MSG_BAD_PIC_STRING = 2518;      // X'09D6'
    public static final int MSG_NON_NUMERIC_DATA = 2520;    // X'09D8'
    public static final int MSG_YEAR_IN_ERA_ZERO = 2521;    // X'09D9'

    // CODATECN.cpy input/output type codes
    public static final String CODATECN_IN_YYYYMMDD = "1";
    public static final String CODATECN_IN_YYYY_MM_DD = "2";
    public static final String CODATECN_OUT_YYYY_MM_DD = "1";
    public static final String CODATECN_OUT_YYYYMMDD = "2";
    public static final String CODATECN_ERROR_INVALID_INPUT = "INVALID INPUT";

    // Lillian epoch: 1582-10-14 = day 0, so 1582-10-15 = day 1 (IBM LE CEEDAYS spec)
    private static final LocalDate LILLIAN_EPOCH = LocalDate.of(1582, 10, 14);
    private static final LocalDate MIN_SUPPORTED_DATE = LocalDate.of(1582, 10, 15);
    private static final int MAX_SUPPORTED_YEAR = 9999;

    private static final DateTimeFormatter FMT_MM_DD_YY =
            DateTimeFormatter.ofPattern(CardDemoConstants.DATE_PATTERN_MM_DD_YY);
    private static final DateTimeFormatter FMT_HH_MM_SS =
            DateTimeFormatter.ofPattern(CardDemoConstants.TIME_PATTERN_HH_MM_SS);
    private static final DateTimeFormatter FMT_YYYY_MM_DD =
            DateTimeFormatter.ofPattern(CardDemoConstants.DATE_PATTERN_YYYY_MM_DD);
    private static final DateTimeFormatter FMT_YYYYMMDD =
            DateTimeFormatter.ofPattern(CardDemoConstants.DATE_PATTERN_YYYYMMDD);
    private static final DateTimeFormatter FMT_TIMESTAMP =
            DateTimeFormatter.ofPattern(CardDemoConstants.TIMESTAMP_PATTERN);

    /**
     * Result of {@code CSUTLDTC} / {@code CEEDAYS} date validation.
     */
    public record DateValidationResult(
            boolean valid,
            int returnCode,
            String severityCode,
            String messageNumber,
            String resultText,
            int lillianDate,
            LocalDate parsedDate,
            String formattedMessage) {

        public boolean isUnsupportedRange() {
            return String.format("%04d", MSG_UNSUPP_RANGE).equals(messageNumber);
        }
    }

    /**
     * Result of {@code COBDATFT} ({@code CODATECN.cpy}) date format conversion.
     */
    public record DateFormatResult(
            boolean valid,
            String outputDate,
            String errorMessage) {
    }

    /**
     * Convenience wrapper for validating a {@code YYYY-MM-DD} date (CardDemo online default).
     */
    public DateValidationResult validateYyyyMmDd(String date) {
        return validateDate(date, "YYYY-MM-DD");
    }

    /**
     * Convenience wrapper for validating a {@code MM/DD/YY} date.
     */
    public DateValidationResult validateMmDdYy(String date) {
        return validateDate(date, "MM/DD/YY");
    }

    /**
     * Port of {@code CSUTLDTC.cbl} calling IBM LE {@code CEEDAYS}.
     *
     * @param date       input date string (up to 10 characters as in {@code LS-DATE})
     * @param dateFormat CEEDAYS picture string (e.g. {@code YYYY-MM-DD}, {@code MM/DD/YY}, {@code YYYYMMDD})
     * @return validation result with exact severity code, CEEDAYS message number, Lillian date, and 80-char message
     */
    public DateValidationResult validateDate(String date, String dateFormat) {
        String rawDate = date == null ? "" : date;
        String rawMask = dateFormat == null ? "" : dateFormat;
        String mask = rawMask.trim().toUpperCase(Locale.ROOT);

        if (mask.isEmpty()) {
            return errorResult(MSG_BAD_PIC_STRING, "Bad Pic String", rawDate, rawMask);
        }

        ParsedMask parsedMask = parseMask(mask);
        if (parsedMask == null) {
            return errorResult(MSG_BAD_PIC_STRING, "Bad Pic String", rawDate, rawMask);
        }

        String candidate = rawDate.trim();
        if (candidate.length() < parsedMask.length) {
            return errorResult(MSG_INSUFFICIENT_DATA, "Insufficient", rawDate, rawMask);
        }
        String slice = candidate.substring(0, parsedMask.length);

        // Verify literal separators match
        for (int i = 0; i < parsedMask.length; i++) {
            char expected = parsedMask.literals[i];
            if (expected != 0 && slice.charAt(i) != expected) {
                return errorResult(MSG_NON_NUMERIC_DATA, "Nonnumeric data", rawDate, rawMask);
            }
        }

        String yearStr = slice.substring(parsedMask.yearStart, parsedMask.yearStart + parsedMask.yearLen);
        String monthStr = slice.substring(parsedMask.monthStart, parsedMask.monthStart + 2);
        String dayStr = slice.substring(parsedMask.dayStart, parsedMask.dayStart + 2);

        if (!isAllDigits(yearStr) || !isAllDigits(monthStr) || !isAllDigits(dayStr)) {
            return errorResult(MSG_NON_NUMERIC_DATA, "Nonnumeric data", rawDate, rawMask);
        }

        int rawYear = Integer.parseInt(yearStr);
        int month = Integer.parseInt(monthStr);
        int day = Integer.parseInt(dayStr);

        int year;
        if (parsedMask.yearLen == 2) {
            // IBM LE century window: 00-49 -> 2000-2049, 50-99 -> 1950-1999
            year = rawYear >= 50 ? 1900 + rawYear : 2000 + rawYear;
        } else {
            year = rawYear;
            if (year == 0) {
                return errorResult(MSG_YEAR_IN_ERA_ZERO, "YearInEra is 0", rawDate, rawMask);
            }
            if (year < 1582 || year > MAX_SUPPORTED_YEAR) {
                return errorResult(MSG_UNSUPP_RANGE, "Unsupp. Range", rawDate, rawMask);
            }
        }

        if (month < 1 || month > 12) {
            return errorResult(MSG_INVALID_MONTH, "Invalid month", rawDate, rawMask);
        }

        int maxDay = daysInMonth(year, month);
        if (day < 1 || day > maxDay) {
            return errorResult(MSG_BAD_DATE_VALUE, "Datevalue error", rawDate, rawMask);
        }

        LocalDate parsed = LocalDate.of(year, month, day);
        if (parsed.isBefore(MIN_SUPPORTED_DATE)) {
            return errorResult(MSG_UNSUPP_RANGE, "Unsupp. Range", rawDate, rawMask);
        }

        int lillian = (int) ChronoUnit.DAYS.between(LILLIAN_EPOCH, parsed);
        String formatted = formatWsMessage(SEVERITY_OK, MSG_VALID, "Date is valid", rawDate, rawMask);
        return new DateValidationResult(
                true,
                SEVERITY_OK,
                format4(SEVERITY_OK),
                format4(MSG_VALID),
                "Date is valid",
                lillian,
                parsed,
                formatted
        );
    }

    /**
     * Exact port of {@code COBDATFT.asm} ({@code CODATECN.cpy}).
     * <ul>
     *   <li>{@code inputType="1"} ({@code YYYYMMDD}) + {@code outputType="1"} ({@code YYYY-MM-DD}):
     *       rejects if position 4 is {@code '-'} or {@code outputType="2"}, else inserts hyphens.</li>
     *   <li>{@code inputType="2"} ({@code YYYY-MM-DD}) + {@code outputType="2"} ({@code YYYYMMDD}):
     *       rejects if {@code outputType="1"}, else strips hyphens.</li>
     *   <li>Any other combination returns {@code errorMessage="INVALID INPUT"}.</li>
     * </ul>
     */
    public DateFormatResult formatDate(String inputType, String inputDate, String outputType) {
        if (inputType == null || inputDate == null || outputType == null) {
            return new DateFormatResult(false, "", CODATECN_ERROR_INVALID_INPUT);
        }

        if (CODATECN_IN_YYYYMMDD.equals(inputType)) {
            if (inputDate.length() < 8 || inputDate.charAt(4) == '-' || CODATECN_OUT_YYYYMMDD.equals(outputType)) {
                return new DateFormatResult(false, "", CODATECN_ERROR_INVALID_INPUT);
            }
            if (!CODATECN_OUT_YYYY_MM_DD.equals(outputType)) {
                return new DateFormatResult(false, "", CODATECN_ERROR_INVALID_INPUT);
            }
            String formatted = inputDate.substring(0, 4)
                    + "-" + inputDate.substring(4, 6)
                    + "-" + inputDate.substring(6, 8);
            return new DateFormatResult(true, formatted, "");
        }

        if (CODATECN_IN_YYYY_MM_DD.equals(inputType)) {
            if (inputDate.length() < 10 || CODATECN_OUT_YYYY_MM_DD.equals(outputType)) {
                return new DateFormatResult(false, "", CODATECN_ERROR_INVALID_INPUT);
            }
            if (!CODATECN_OUT_YYYYMMDD.equals(outputType)) {
                return new DateFormatResult(false, "", CODATECN_ERROR_INVALID_INPUT);
            }
            String formatted = inputDate.substring(0, 4)
                    + inputDate.substring(5, 7)
                    + inputDate.substring(8, 10);
            return new DateFormatResult(true, formatted, "");
        }

        return new DateFormatResult(false, "", CODATECN_ERROR_INVALID_INPUT);
    }

    public boolean isLeapYear(int year) {
        return Year.isLeap(year);
    }

    public String formatMmDdYy(LocalDate date) {
        return date.format(FMT_MM_DD_YY);
    }

    public String formatHhMmSs(LocalTime time) {
        return time.format(FMT_HH_MM_SS);
    }

    public String formatYyyyMmDd(LocalDate date) {
        return date.format(FMT_YYYY_MM_DD);
    }

    public String formatYyyyMmDdCompact(LocalDate date) {
        return date.format(FMT_YYYYMMDD);
    }

    public String formatTimestamp(LocalDateTime dateTime) {
        return dateTime.format(FMT_TIMESTAMP);
    }

    private static DateValidationResult errorResult(int msgNo, String resultText, String rawDate, String rawMask) {
        return new DateValidationResult(
                false,
                SEVERITY_ERROR,
                format4(SEVERITY_ERROR),
                format4(msgNo),
                resultText,
                0,
                null,
                formatWsMessage(SEVERITY_ERROR, msgNo, resultText, rawDate, rawMask)
        );
    }

    /**
     * Formats the exact 80-character {@code WS-MESSAGE} layout from {@code CSUTLDTC.cbl}:
     * <pre>
     * 02 WS-SEVERITY  PIC X(04).
     * 02 FILLER       PIC X(11) VALUE 'Mesg Code:'.
     * 02 WS-MSG-NO    PIC X(04).
     * 02 FILLER       PIC X(01) VALUE SPACE.
     * 02 WS-RESULT    PIC X(15).
     * 02 FILLER       PIC X(01) VALUE SPACE.
     * 02 FILLER       PIC X(09) VALUE 'TstDate:'.
     * 02 WS-DATE      PIC X(10).
     * 02 FILLER       PIC X(01) VALUE SPACE.
     * 02 FILLER       PIC X(10) VALUE 'Mask used:'.
     * 02 WS-DATE-FMT  PIC X(10).
     * 02 FILLER       PIC X(04) VALUE SPACES.
     * </pre>
     */
    private static String formatWsMessage(int severity, int msgNo, String resultText, String date, String mask) {
        return format4(severity)
                + padRight("Mesg Code:", 11)
                + format4(msgNo)
                + " "
                + padRight(resultText, 15)
                + " "
                + padRight("TstDate:", 9)
                + padRight(date, 10)
                + " "
                + padRight("Mask used:", 10)
                + padRight(mask, 10)
                + "    ";
    }

    private static String format4(int value) {
        return String.format("%04d", value);
    }

    private static String padRight(String value, int width) {
        String s = value == null ? "" : value;
        if (s.length() >= width) {
            return s.substring(0, width);
        }
        return s + " ".repeat(width - s.length());
    }

    private static boolean isAllDigits(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static int daysInMonth(int year, int month) {
        return switch (month) {
            case 1, 3, 5, 7, 8, 10, 12 -> 31;
            case 4, 6, 9, 11 -> 30;
            case 2 -> Year.isLeap(year) ? 29 : 28;
            default -> 0;
        };
    }

    private static ParsedMask parseMask(String mask) {
        int n = mask.length();
        char[] literals = new char[n];
        int yearStart = -1;
        int yearLen = 0;
        int monthStart = -1;
        int dayStart = -1;

        int i = 0;
        while (i < n) {
            if (mask.startsWith("YYYY", i)) {
                if (yearStart != -1) {
                    return null;
                }
                yearStart = i;
                yearLen = 4;
                i += 4;
            } else if (mask.startsWith("YY", i)) {
                if (yearStart != -1) {
                    return null;
                }
                yearStart = i;
                yearLen = 2;
                i += 2;
            } else if (mask.startsWith("MM", i)) {
                if (monthStart != -1) {
                    return null;
                }
                monthStart = i;
                i += 2;
            } else if (mask.startsWith("DD", i)) {
                if (dayStart != -1) {
                    return null;
                }
                dayStart = i;
                i += 2;
            } else {
                char ch = mask.charAt(i);
                if (ch == '-' || ch == '/' || ch == '.' || ch == ' ') {
                    literals[i] = ch;
                    i++;
                } else {
                    return null;
                }
            }
        }

        if (yearStart == -1 || monthStart == -1 || dayStart == -1) {
            return null;
        }
        return new ParsedMask(n, yearStart, yearLen, monthStart, dayStart, literals);
    }

    private record ParsedMask(
            int length,
            int yearStart,
            int yearLen,
            int monthStart,
            int dayStart,
            char[] literals) {
    }
}
