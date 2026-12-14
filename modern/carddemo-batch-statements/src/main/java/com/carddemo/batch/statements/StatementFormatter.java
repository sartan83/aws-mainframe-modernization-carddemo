package com.carddemo.batch.statements;

import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.TransactionEntity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Exact statement formatter replicating {@code CBSTM03A.CBL} plain-text (80-column)
 * and HTML (100-column) statement layouts.
 */
public final class StatementFormatter {

    public static final int TEXT_LINE_WIDTH = 80;
    public static final int HTML_LINE_WIDTH = 100;

    private static final String ST_LINE0 = "*".repeat(31) + "START OF STATEMENT" + "*".repeat(31);
    private static final String ST_DASHES = "-".repeat(80);
    private static final String ST_LINE6 = " ".repeat(33) + "Basic Details " + " ".repeat(33);
    private static final String ST_LINE11 = " ".repeat(30) + "TRANSACTION SUMMARY " + " ".repeat(30);
    private static final String ST_LINE13 = padRight("Tran ID         ", 16)
            + padRight("Tran Details    ", 51)
            + "  Tran Amount";
    private static final String ST_LINE15 = "*".repeat(32) + "END OF STATEMENT" + "*".repeat(32);

    private StatementFormatter() {
    }

    public record FormattedStatement(
            List<String> textLines,
            List<String> htmlLines,
            BigDecimal totalTransactionAmount
    ) {
        public FormattedStatement {
            textLines = List.copyOf(textLines);
            htmlLines = List.copyOf(htmlLines);
        }
    }

    public static FormattedStatement formatStatement(
            CustomerEntity customer,
            AccountEntity account,
            List<TransactionEntity> transactions
    ) {
        String stName = padRight(
                delimitedBySingleSpace(customer.getFirstName()) + " "
                        + delimitedBySingleSpace(customer.getMiddleName()) + " "
                        + delimitedBySingleSpace(customer.getLastName()) + " ",
                75
        );
        String stAdd1 = padRight(nullSafe(customer.getAddrLine1()), 50);
        String stAdd2 = padRight(nullSafe(customer.getAddrLine2()), 50);
        String stAdd3 = padRight(
                delimitedBySingleSpace(customer.getAddrLine3()) + " "
                        + delimitedBySingleSpace(customer.getAddrStateCd()) + " "
                        + delimitedBySingleSpace(customer.getAddrCountryCd()) + " "
                        + delimitedBySingleSpace(customer.getAddrZip()) + " ",
                80
        );

        String stAcctId = padRight(String.format("%011d", account.getAcctId()), 20);
        String stCurrBal = formatPic9_9v99Minus(account.getCurrBal());
        int fico = customer.getFicoCreditScore() == null ? 0 : customer.getFicoCreditScore();
        String stFicoScore = padRight(String.format("%03d", fico), 20);

        List<String> textLines = new ArrayList<>();
        List<String> htmlLines = new ArrayList<>();

        // Plain-text header (5000-CREATE-STATEMENT)
        textLines.add(ST_LINE0);
        textLines.add(stName + "     ");
        textLines.add(stAdd1 + " ".repeat(30));
        textLines.add(stAdd2 + " ".repeat(30));
        textLines.add(stAdd3);
        textLines.add(ST_DASHES);
        textLines.add(ST_LINE6);
        textLines.add(ST_DASHES);
        textLines.add("Account ID         :" + stAcctId + " ".repeat(40));
        textLines.add("Current Balance    :" + stCurrBal + " ".repeat(47));
        textLines.add("FICO Score         :" + stFicoScore + " ".repeat(40));
        textLines.add(ST_DASHES);
        textLines.add(ST_LINE11);
        textLines.add(ST_DASHES);
        textLines.add(ST_LINE13);
        textLines.add(ST_DASHES);

        // HTML header (5100-WRITE-HTML-HEADER)
        addHtml(htmlLines, "<!DOCTYPE html>");
        addHtml(htmlLines, "<html lang=\"en\">");
        addHtml(htmlLines, "<head>");
        addHtml(htmlLines, "<meta charset=\"utf-8\">");
        addHtml(htmlLines, "<title>HTML Table Layout</title>");
        addHtml(htmlLines, "</head>");
        addHtml(htmlLines, "<body style=\"margin:0px;\">");
        addHtml(htmlLines, "<table  align=\"center\" frame=\"box\" style=\"width:70%; font:12px Segoe UI,sans-serif;\">");
        addHtml(htmlLines, "<tr>");
        addHtml(htmlLines, "<td colspan=\"3\" style=\"padding:0px 5px;background-color:#1d1d96b3;\">");
        addHtml(htmlLines, "<h3>Statement for Account Number: " + stAcctId + "</h3>");
        addHtml(htmlLines, "</td>");
        addHtml(htmlLines, "</tr>");
        addHtml(htmlLines, "<tr>");
        addHtml(htmlLines, "<td colspan=\"3\" style=\"padding:0px 5px;background-color:#FFAF33;\">");
        addHtml(htmlLines, "<p style=\"font-size:16px\">Bank of XYZ</p>");
        addHtml(htmlLines, "<p>410 Terry Ave N</p>");
        addHtml(htmlLines, "<p>Seattle WA 99999</p>");
        addHtml(htmlLines, "</td>");
        addHtml(htmlLines, "</tr>");
        addHtml(htmlLines, "<tr>");
        addHtml(htmlLines, "<td colspan=\"3\" style=\"padding:0px 5px;background-color:#f2f2f2;\">");

        // HTML customer name, address, basic details (5200-WRITE-HTML-NMADBS)
        String l23Name = padRight(stName, 50);
        addHtml(htmlLines, "<p style=\"font-size:16px\">" + delimitedByDoubleSpace(l23Name) + "  </p>");
        addHtml(htmlLines, "<p>" + delimitedByDoubleSpace(stAdd1) + "  </p>");
        addHtml(htmlLines, "<p>" + delimitedByDoubleSpace(stAdd2) + "  </p>");
        addHtml(htmlLines, "<p>" + delimitedByDoubleSpace(stAdd3) + "  </p>");
        addHtml(htmlLines, "</td>");
        addHtml(htmlLines, "</tr>");
        addHtml(htmlLines, "<tr>");
        addHtml(htmlLines, "<td colspan=\"3\" style=\"padding:0px 5px;background-color:#33FFD1; text-align:center;\">");
        addHtml(htmlLines, "<p style=\"font-size:16px\">Basic Details</p>");
        addHtml(htmlLines, "</td>");
        addHtml(htmlLines, "</tr>");
        addHtml(htmlLines, "<tr>");
        addHtml(htmlLines, "<td colspan=\"3\" style=\"padding:0px 5px;background-color:#f2f2f2;\">");
        addHtml(htmlLines, "<p>Account ID         : " + stAcctId + "</p>");
        addHtml(htmlLines, "<p>Current Balance    : " + stCurrBal + "</p>");
        addHtml(htmlLines, "<p>FICO Score         : " + stFicoScore + "</p>");
        addHtml(htmlLines, "</td>");
        addHtml(htmlLines, "</tr>");
        addHtml(htmlLines, "<tr>");
        addHtml(htmlLines, "<td colspan=\"3\" style=\"padding:0px 5px;background-color:#33FFD1; text-align:center;\">");
        addHtml(htmlLines, "<p style=\"font-size:16px\">Transaction Summary</p>");
        addHtml(htmlLines, "</td>");
        addHtml(htmlLines, "</tr>");
        addHtml(htmlLines, "<tr>");
        addHtml(htmlLines, "<td style=\"width:25%; padding:0px 5px; background-color:#33FF5E; text-align:left;\">");
        addHtml(htmlLines, "<p style=\"font-size:16px\">Tran ID</p>");
        addHtml(htmlLines, "</td>");
        addHtml(htmlLines, "<td style=\"width:55%; padding:0px 5px; background-color:#33FF5E; text-align:left;\">");
        addHtml(htmlLines, "<p style=\"font-size:16px\">Tran Details</p>");
        addHtml(htmlLines, "</td>");
        addHtml(htmlLines, "<td style=\"width:20%; padding:0px 5px; background-color:#33FF5E; text-align:right;\">");
        addHtml(htmlLines, "<p style=\"font-size:16px\">Amount</p>");
        addHtml(htmlLines, "</td>");
        addHtml(htmlLines, "</tr>");

        // Transaction detail lines (6000-WRITE-TRANS)
        BigDecimal totalAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (TransactionEntity tx : transactions) {
            BigDecimal amt = (tx.getTranAmt() == null ? BigDecimal.ZERO : tx.getTranAmt())
                    .setScale(2, RoundingMode.HALF_UP);
            totalAmount = totalAmount.add(amt).setScale(2, RoundingMode.HALF_UP);

            String stTranId = padRight(nullSafe(tx.getTranId()), 16);
            String stTranDt = padRight(nullSafe(tx.getTranDesc()), 49);
            String stTranAmt = formatPicZ_9v99Minus(amt);

            textLines.add(stTranId + " " + stTranDt + "$" + stTranAmt);

            addHtml(htmlLines, "<tr>");
            addHtml(htmlLines, "<td style=\"width:25%; padding:0px 5px; background-color:#f2f2f2; text-align:left;\">");
            addHtml(htmlLines, "<p>" + stTranId + "</p>");
            addHtml(htmlLines, "</td>");
            addHtml(htmlLines, "<td style=\"width:55%; padding:0px 5px; background-color:#f2f2f2; text-align:left;\">");
            addHtml(htmlLines, "<p>" + stTranDt + "</p>");
            addHtml(htmlLines, "</td>");
            addHtml(htmlLines, "<td style=\"width:20%; padding:0px 5px; background-color:#f2f2f2; text-align:right;\">");
            addHtml(htmlLines, "<p>" + stTranAmt + "</p>");
            addHtml(htmlLines, "</td>");
            addHtml(htmlLines, "</tr>");
        }

        // Plain-text footer (4000-TRNXFILE-GET)
        textLines.add(ST_DASHES);
        textLines.add("Total EXP:" + " ".repeat(56) + "$" + formatPicZ_9v99Minus(totalAmount));
        textLines.add(ST_LINE15);

        // HTML footer (4000-TRNXFILE-GET)
        addHtml(htmlLines, "<tr>");
        addHtml(htmlLines, "<td colspan=\"3\" style=\"padding:0px 5px;background-color:#1d1d96b3;\">");
        addHtml(htmlLines, "<h3>End of Statement</h3>");
        addHtml(htmlLines, "</td>");
        addHtml(htmlLines, "</tr>");
        addHtml(htmlLines, "</table>");
        addHtml(htmlLines, "</body>");
        addHtml(htmlLines, "</html>");

        return new FormattedStatement(textLines, htmlLines, totalAmount);
    }

    /**
     * Formats a decimal amount matching COBOL {@code PIC 9(9).99-} (13 characters).
     */
    public static String formatPic9_9v99Minus(BigDecimal amount) {
        BigDecimal val = (amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.HALF_UP);
        boolean negative = val.signum() < 0;
        long totalCents = val.abs().movePointRight(2).longValueExact();
        long integerPart = (totalCents / 100) % 1_000_000_000L;
        long fractionalPart = totalCents % 100;
        return String.format("%09d.%02d%c", integerPart, fractionalPart, negative ? '-' : ' ');
    }

    /**
     * Formats a decimal amount matching COBOL {@code PIC Z(9).99-} (13 characters).
     */
    public static String formatPicZ_9v99Minus(BigDecimal amount) {
        BigDecimal val = (amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.HALF_UP);
        boolean negative = val.signum() < 0;
        long totalCents = val.abs().movePointRight(2).longValueExact();
        long integerPart = (totalCents / 100) % 1_000_000_000L;
        long fractionalPart = totalCents % 100;
        String intStr = integerPart == 0 ? " ".repeat(9) : String.format("%9d", integerPart);
        return String.format("%s.%02d%c", intStr, fractionalPart, negative ? '-' : ' ');
    }

    static String delimitedBySingleSpace(String value) {
        String s = nullSafe(value);
        int idx = s.indexOf(' ');
        return idx < 0 ? s : s.substring(0, idx);
    }

    static String delimitedByDoubleSpace(String value) {
        String s = nullSafe(value);
        int idx = s.indexOf("  ");
        return idx < 0 ? s : s.substring(0, idx);
    }

    static String padRight(String value, int width) {
        String s = nullSafe(value);
        if (s.length() >= width) {
            return s.substring(0, width);
        }
        return s + " ".repeat(width - s.length());
    }

    private static void addHtml(List<String> lines, String line) {
        lines.add(padRight(line, HTML_LINE_WIDTH));
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }
}
