package com.carddemo.batch.readers.io;

import com.carddemo.batch.readers.model.DateFormatUtility;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.Comp3Codec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.ZonedDecimalCodec;
import com.carddemo.data.entity.AccountEntity;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Exact record formatters for {@code CBACT01C.cbl} ({@code READACCT.jcl}):
 * <ul>
 *     <li>{@code OUTFILE} ({@code LRECL=107, RECFM=FB}) with COMP-3 {@code OUT-ACCT-CURR-CYC-DEBIT}</li>
 *     <li>{@code ARRYFILE} ({@code LRECL=110, RECFM=FB}) with 5-element array of zoned + COMP-3 balances</li>
 *     <li>{@code VBRCFILE} ({@code LRECL=84, RECFM=VB}) with 12-byte {@code VBRC-REC1} and 39-byte {@code VBRC-REC2}</li>
 *     <li>{@code SYSOUT} display lines matching {@code 1100-DISPLAY-ACCT-RECORD}</li>
 * </ul>
 */
public final class Cbact01cRecordFormatter {

    public static final int OUTFILE_RECORD_LENGTH = 107;
    public static final int ARRYFILE_RECORD_LENGTH = 110;
    public static final int VBRC_REC1_LENGTH = 12;
    public static final int VBRC_REC2_LENGTH = 39;

    public static final BigDecimal DEFAULT_ZERO_CYCLE_DEBIT = new BigDecimal("2525.00");
    public static final BigDecimal ARRAY_DEBIT_1 = new BigDecimal("1005.00");
    public static final BigDecimal ARRAY_DEBIT_2 = new BigDecimal("1525.00");
    public static final BigDecimal ARRAY_BAL_3 = new BigDecimal("-1025.00");
    public static final BigDecimal ARRAY_DEBIT_3 = new BigDecimal("-2500.00");

    private Cbact01cRecordFormatter() {
    }

    public static List<String> formatDisplayLines(AccountEntity acct) {
        List<String> lines = new ArrayList<>(15);
        lines.add("ACCT-ID                 :" + EbcdicCodec.padLeftZero(acct.getAcctId(), 11));
        lines.add("ACCT-ACTIVE-STATUS      :" + EbcdicCodec.padRight(acct.getActiveStatus(), 1));
        lines.add("ACCT-CURR-BAL           :" + ZonedDecimalCodec.encode(acct.getCurrBal(), 12, 2));
        lines.add("ACCT-CREDIT-LIMIT       :" + ZonedDecimalCodec.encode(acct.getCreditLimit(), 12, 2));
        lines.add("ACCT-CASH-CREDIT-LIMIT  :" + ZonedDecimalCodec.encode(acct.getCashCreditLimit(), 12, 2));
        lines.add("ACCT-OPEN-DATE          :" + EbcdicCodec.padRight(acct.getOpenDate(), 10));
        lines.add("ACCT-EXPIRAION-DATE     :" + EbcdicCodec.padRight(acct.getExpirationDate(), 10));
        lines.add("ACCT-REISSUE-DATE       :" + EbcdicCodec.padRight(acct.getReissueDate(), 10));
        lines.add("ACCT-CURR-CYC-CREDIT    :" + ZonedDecimalCodec.encode(acct.getCurrCycCredit(), 12, 2));
        lines.add("ACCT-CURR-CYC-DEBIT     :" + ZonedDecimalCodec.encode(acct.getCurrCycDebit(), 12, 2));
        lines.add("ACCT-GROUP-ID           :" + EbcdicCodec.padRight(acct.getGroupId(), 10));
        lines.add("-------------------------------------------------");
        lines.add("VBRC-REC1:" + formatVbrcRec1(acct));
        lines.add("VBRC-REC2:" + formatVbrcRec2(acct));
        lines.add(AccountRecordCodec.formatAscii(acct));
        return lines;
    }

    public static BigDecimal resolveOutCurrCycDebit(AccountEntity acct) {
        BigDecimal debit = acct.getCurrCycDebit();
        if (debit == null || debit.compareTo(BigDecimal.ZERO) == 0) {
            return DEFAULT_ZERO_CYCLE_DEBIT;
        }
        return debit;
    }

    /**
     * Builds the 107-byte {@code OUT-ACCT-REC} record with binary COMP-3 {@code OUT-ACCT-CURR-CYC-DEBIT} at offset 90..96.
     */
    public static byte[] formatOutFileRecord(AccountEntity acct, boolean ebcdic) {
        byte[] buf = new byte[OUTFILE_RECORD_LENGTH];
        int pos = 0;

        pos = writeText(buf, pos, EbcdicCodec.padLeftZero(acct.getAcctId(), 11), ebcdic);
        pos = writeText(buf, pos, EbcdicCodec.padRight(acct.getActiveStatus(), 1), ebcdic);
        pos = writeZoned(buf, pos, acct.getCurrBal(), 12, 2, ebcdic);
        pos = writeZoned(buf, pos, acct.getCreditLimit(), 12, 2, ebcdic);
        pos = writeZoned(buf, pos, acct.getCashCreditLimit(), 12, 2, ebcdic);
        pos = writeText(buf, pos, EbcdicCodec.padRight(acct.getOpenDate(), 10), ebcdic);
        pos = writeText(buf, pos, EbcdicCodec.padRight(acct.getExpirationDate(), 10), ebcdic);
        String compactReissue = DateFormatUtility.toCompactYyyyMmDd(acct.getReissueDate());
        pos = writeText(buf, pos, EbcdicCodec.padRight(compactReissue, 10), ebcdic);
        pos = writeZoned(buf, pos, acct.getCurrCycCredit(), 12, 2, ebcdic);

        byte[] comp3Debit = Comp3Codec.encode(resolveOutCurrCycDebit(acct), 12, 2);
        System.arraycopy(comp3Debit, 0, buf, pos, comp3Debit.length);
        pos += comp3Debit.length;

        pos = writeText(buf, pos, EbcdicCodec.padRight(acct.getGroupId(), 10), ebcdic);
        if (pos != OUTFILE_RECORD_LENGTH) {
            throw new IllegalStateException("Expected OUTFILE length " + OUTFILE_RECORD_LENGTH + " but wrote " + pos);
        }
        return buf;
    }

    /**
     * Builds the 110-byte {@code ARR-ARRAY-REC} record with 5 slots of (12-byte zoned + 7-byte COMP-3) + 4-byte filler.
     */
    public static byte[] formatArryFileRecord(AccountEntity acct, boolean ebcdic) {
        byte[] buf = new byte[ARRYFILE_RECORD_LENGTH];
        int pos = 0;

        pos = writeText(buf, pos, EbcdicCodec.padLeftZero(acct.getAcctId(), 11), ebcdic);

        BigDecimal[] bals = {
                acct.getCurrBal() == null ? BigDecimal.ZERO : acct.getCurrBal(),
                acct.getCurrBal() == null ? BigDecimal.ZERO : acct.getCurrBal(),
                ARRAY_BAL_3,
                BigDecimal.ZERO,
                BigDecimal.ZERO
        };
        BigDecimal[] debits = {
                ARRAY_DEBIT_1,
                ARRAY_DEBIT_2,
                ARRAY_DEBIT_3,
                BigDecimal.ZERO,
                BigDecimal.ZERO
        };

        for (int i = 0; i < 5; i++) {
            pos = writeZoned(buf, pos, bals[i], 12, 2, ebcdic);
            byte[] comp3 = Comp3Codec.encode(debits[i], 12, 2);
            System.arraycopy(comp3, 0, buf, pos, comp3.length);
            pos += comp3.length;
        }

        pos = writeText(buf, pos, "    ", ebcdic);
        if (pos != ARRYFILE_RECORD_LENGTH) {
            throw new IllegalStateException("Expected ARRYFILE length " + ARRYFILE_RECORD_LENGTH + " but wrote " + pos);
        }
        return buf;
    }

    public static String formatVbrcRec1(AccountEntity acct) {
        return EbcdicCodec.padLeftZero(acct.getAcctId(), 11)
                + EbcdicCodec.padRight(acct.getActiveStatus(), 1);
    }

    public static String formatVbrcRec2(AccountEntity acct) {
        String reissue = acct.getReissueDate() == null ? "" : acct.getReissueDate();
        String yyyy = reissue.length() >= 4 ? reissue.substring(0, 4) : EbcdicCodec.padRight(reissue, 4);
        return EbcdicCodec.padLeftZero(acct.getAcctId(), 11)
                + ZonedDecimalCodec.encode(acct.getCurrBal(), 12, 2)
                + ZonedDecimalCodec.encode(acct.getCreditLimit(), 12, 2)
                + yyyy;
    }

    /**
     * Wraps a variable-length payload with an IBM z/OS 4-byte RDW (big-endian length + 4, 0x00, 0x00).
     */
    public static byte[] wrapIbmRdw(byte[] payload) {
        int totalLen = payload.length + 4;
        byte[] out = new byte[totalLen];
        out[0] = (byte) ((totalLen >>> 8) & 0xFF);
        out[1] = (byte) (totalLen & 0xFF);
        out[2] = 0;
        out[3] = 0;
        System.arraycopy(payload, 0, out, 4, payload.length);
        return out;
    }

    private static int writeText(byte[] target, int offset, String value, boolean ebcdic) {
        byte[] encoded = ebcdic
                ? EbcdicCodec.encodeFixed(value, value.length())
                : value.getBytes(StandardCharsets.ISO_8859_1);
        System.arraycopy(encoded, 0, target, offset, encoded.length);
        return offset + encoded.length;
    }

    private static int writeZoned(byte[] target, int offset, BigDecimal value, int totalDigits, int scale, boolean ebcdic) {
        byte[] encoded = ebcdic
                ? ZonedDecimalCodec.encodeEbcdic(value, totalDigits, scale)
                : ZonedDecimalCodec.encode(value, totalDigits, scale).getBytes(StandardCharsets.ISO_8859_1);
        System.arraycopy(encoded, 0, target, offset, encoded.length);
        return offset + encoded.length;
    }
}
