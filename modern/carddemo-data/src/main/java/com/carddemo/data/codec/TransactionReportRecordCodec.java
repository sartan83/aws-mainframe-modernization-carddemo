package com.carddemo.data.codec;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Fixed-width formatter for CVTRA07Y.cpy (Daily Transaction Report, 133-byte print lines).
 */
public final class TransactionReportRecordCodec {

    public static final int LINE_LENGTH = 133;

    private static final DecimalFormatSymbols US_SYMBOLS = DecimalFormatSymbols.getInstance(Locale.US);

    private TransactionReportRecordCodec() {
    }

    public static String formatNameHeader(String startDate, String endDate) {
        String raw = EbcdicCodec.padRight("DALYREPT", 38)
                + EbcdicCodec.padRight("Daily Transaction Report", 41)
                + EbcdicCodec.padRight("Date Range: ", 12)
                + EbcdicCodec.padRight(startDate, 10)
                + " to "
                + EbcdicCodec.padRight(endDate, 10);
        return EbcdicCodec.padRight(raw, LINE_LENGTH);
    }

    public static String formatColumnHeader1() {
        String raw = EbcdicCodec.padRight("Transaction ID", 17)
                + EbcdicCodec.padRight("Account ID", 12)
                + EbcdicCodec.padRight("Transaction Type", 19)
                + EbcdicCodec.padRight("Tran Category", 35)
                + EbcdicCodec.padRight("Tran Source", 14)
                + " "
                + EbcdicCodec.padRight("        Amount", 16);
        return EbcdicCodec.padRight(raw, LINE_LENGTH);
    }

    public static String formatColumnHeader2() {
        return "-".repeat(LINE_LENGTH);
    }

    public static String formatDetailLine(
            String tranId,
            String accountId,
            String tranTypeCd,
            String tranTypeDesc,
            int tranCatCd,
            String tranCatDesc,
            String tranSource,
            BigDecimal amount) {
        String raw = EbcdicCodec.padRight(tranId, 16)
                + " "
                + EbcdicCodec.padRight(accountId, 11)
                + " "
                + EbcdicCodec.padRight(tranTypeCd, 2)
                + "-"
                + EbcdicCodec.padRight(tranTypeDesc, 15)
                + " "
                + EbcdicCodec.padLeftZero(tranCatCd, 4)
                + "-"
                + EbcdicCodec.padRight(tranCatDesc, 29)
                + " "
                + EbcdicCodec.padRight(tranSource, 10)
                + "    "
                + formatAmountMinus(amount)
                + "  ";
        return EbcdicCodec.padRight(raw, LINE_LENGTH);
    }

    public static String formatPageTotal(BigDecimal total) {
        String raw = EbcdicCodec.padRight("Page Total", 11)
                + ".".repeat(86)
                + formatAmountPlus(total);
        return EbcdicCodec.padRight(raw, LINE_LENGTH);
    }

    public static String formatAccountTotal(BigDecimal total) {
        String raw = EbcdicCodec.padRight("Account Total", 13)
                + ".".repeat(84)
                + formatAmountPlus(total);
        return EbcdicCodec.padRight(raw, LINE_LENGTH);
    }

    public static String formatGrandTotal(BigDecimal total) {
        String raw = EbcdicCodec.padRight("Grand Total", 11)
                + ".".repeat(86)
                + formatAmountPlus(total);
        return EbcdicCodec.padRight(raw, LINE_LENGTH);
    }

    /**
     * Formats PIC -ZZZ,ZZZ,ZZZ.ZZ (15 chars).
     */
    static String formatAmountMinus(BigDecimal amount) {
        BigDecimal scaled = (amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.HALF_UP);
        DecimalFormat df = new DecimalFormat("###,###,##0.00", US_SYMBOLS);
        String sign = scaled.signum() < 0 ? "-" : " ";
        String formatted = df.format(scaled.abs());
        return sign + leftPad(formatted, 14);
    }

    /**
     * Formats PIC +ZZZ,ZZZ,ZZZ.ZZ (15 chars).
     */
    static String formatAmountPlus(BigDecimal amount) {
        BigDecimal scaled = (amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.HALF_UP);
        DecimalFormat df = new DecimalFormat("###,###,##0.00", US_SYMBOLS);
        String sign = scaled.signum() < 0 ? "-" : "+";
        String formatted = df.format(scaled.abs());
        return sign + leftPad(formatted, 14);
    }

    private static String leftPad(String s, int width) {
        if (s.length() >= width) {
            return s.substring(s.length() - width);
        }
        return " ".repeat(width - s.length()) + s;
    }
}
