package com.carddemo.batch.readers.model;

/**
 * Java equivalent of mainframe assembler routine {@code COBDATFT.asm} and copybook {@code CODATECN.cpy}.
 * <ul>
 *     <li>Input type {@code '1'} ({@code YYYYMMDD}) + output type {@code '1'} -&gt; {@code YYYY-MM-DD}</li>
 *     <li>Input type {@code '2'} ({@code YYYY-MM-DD}) + output type {@code '2'} -&gt; {@code YYYYMMDD}</li>
 * </ul>
 */
public final class DateFormatUtility {

    public static final String INVALID_INPUT_MSG = "INVALID INPUT";

    private DateFormatUtility() {
    }

    public record DateFormatResult(String outputDate, String errorMessage) {
        public boolean isValid() {
            return errorMessage == null || errorMessage.isEmpty();
        }
    }

    public static DateFormatResult format(char inputType, char outputType, String inputDate) {
        String raw = inputDate == null ? "" : inputDate;
        if (inputType == '1') {
            if (raw.length() < 8 || (raw.length() > 4 && raw.charAt(4) == '-') || outputType == '2') {
                return new DateFormatResult("", INVALID_INPUT_MSG);
            }
            String formatted = raw.substring(0, 4) + "-" + raw.substring(4, 6) + "-" + raw.substring(6, 8);
            return new DateFormatResult(formatted, "");
        }
        if (inputType == '2') {
            if (raw.length() < 10 || outputType == '1') {
                return new DateFormatResult("", INVALID_INPUT_MSG);
            }
            String formatted = raw.substring(0, 4) + raw.substring(5, 7) + raw.substring(8, 10);
            return new DateFormatResult(formatted, "");
        }
        return new DateFormatResult("", INVALID_INPUT_MSG);
    }

    /**
     * Convenience wrapper matching {@code CBACT01C} lines 223-233 ({@code TYPE='2'}, {@code OUTTYPE='2'}).
     */
    public static String toCompactYyyyMmDd(String isoDate) {
        DateFormatResult result = format('2', '2', isoDate);
        return result.isValid() ? result.outputDate() : "";
    }
}
