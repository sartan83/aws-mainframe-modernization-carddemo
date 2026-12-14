package com.carddemo.batch.readers.io;

import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;

/**
 * Exact formatter and sort comparator for {@code PRTCATBL.jcl} ({@code STEP10R} DFSORT):
 * <pre>
 * SORT FIELDS=(TRANCAT-ACCT-ID,A,TRANCAT-TYPE-CD,A,TRANCAT-CD,A)
 * OUTREC FIELDS=(TRANCAT-ACCT-ID,X,TRANCAT-TYPE-CD,X,TRANCAT-CD,X,TRAN-CAT-BAL,EDIT=(TTTTTTTTT.TT),9X)
 * DCB=(LRECL=40,RECFM=FB)
 * </pre>
 */
public final class PrtcatblRecordFormatter {

    public static final int REPORT_RECORD_LENGTH = 40;

    public static final Comparator<TransactionCategoryBalanceEntity> SORT_COMPARATOR =
            Comparator.comparingLong(TransactionCategoryBalanceEntity::getAcctId)
                    .thenComparing(e -> e.getTranTypeCd() == null ? "" : e.getTranTypeCd())
                    .thenComparingInt(e -> e.getTranCatCd() == null ? 0 : e.getTranCatCd());

    private PrtcatblRecordFormatter() {
    }

    public static String formatReportLine(TransactionCategoryBalanceEntity entity) {
        BigDecimal bal = (entity.getTranCatBal() == null ? BigDecimal.ZERO : entity.getTranCatBal())
                .abs()
                .setScale(2, RoundingMode.HALF_UP);
        String unscaled = bal.unscaledValue().toString();
        String paddedDigits = "0".repeat(Math.max(0, 11 - unscaled.length())) + unscaled;
        if (paddedDigits.length() > 11) {
            paddedDigits = paddedDigits.substring(paddedDigits.length() - 11);
        }
        String formattedBal = paddedDigits.substring(0, 9) + "." + paddedDigits.substring(9, 11);

        String raw = EbcdicCodec.padLeftZero(entity.getAcctId(), 11)
                + " "
                + EbcdicCodec.padRight(entity.getTranTypeCd(), 2)
                + " "
                + EbcdicCodec.padLeftZero(entity.getTranCatCd(), 4)
                + " "
                + formattedBal;
        return EbcdicCodec.padRight(raw, REPORT_RECORD_LENGTH);
    }
}
