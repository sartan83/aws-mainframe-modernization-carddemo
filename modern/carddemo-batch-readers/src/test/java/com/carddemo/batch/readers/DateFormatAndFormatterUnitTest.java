package com.carddemo.batch.readers;

import com.carddemo.batch.readers.io.Cbact01cRecordFormatter;
import com.carddemo.batch.readers.io.PrtcatblRecordFormatter;
import com.carddemo.batch.readers.model.DateFormatUtility;
import com.carddemo.data.codec.Comp3Codec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.ZonedDecimalCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DateFormatAndFormatterUnitTest {

    @Test
    void cobdatftDateFormattingMatchesAssemblerLogic() {
        DateFormatUtility.DateFormatResult toIso = DateFormatUtility.format('1', '1', "20250520");
        assertTrue(toIso.isValid());
        assertEquals("2025-05-20", toIso.outputDate());

        DateFormatUtility.DateFormatResult toCompact = DateFormatUtility.format('2', '2', "2025-05-20");
        assertTrue(toCompact.isValid());
        assertEquals("20250520", toCompact.outputDate());
        assertEquals("20250520", DateFormatUtility.toCompactYyyyMmDd("2025-05-20"));

        assertFalse(DateFormatUtility.format('1', '2', "20250520").isValid());
        assertEquals(DateFormatUtility.INVALID_INPUT_MSG, DateFormatUtility.format('1', '1', "2025-05-20").errorMessage());
        assertFalse(DateFormatUtility.format('2', '1', "2025-05-20").isValid());
        assertFalse(DateFormatUtility.format('9', '1', "20250520").isValid());
    }

    @Test
    void cbact01cFormattersProduceExactMainframeRecordLayouts() {
        AccountEntity acct = new AccountEntity();
        acct.setAcctId(1L);
        acct.setActiveStatus("Y");
        acct.setCurrBal(new BigDecimal("19.40"));
        acct.setCreditLimit(new BigDecimal("202.00"));
        acct.setCashCreditLimit(new BigDecimal("102.00"));
        acct.setOpenDate("2014-11-20");
        acct.setExpirationDate("2025-05-20");
        acct.setReissueDate("2025-05-20");
        acct.setCurrCycCredit(BigDecimal.ZERO);
        acct.setCurrCycDebit(BigDecimal.ZERO);
        acct.setGroupId("A000000000");

        // OUTFILE (107 bytes, EBCDIC + COMP-3)
        byte[] outEbcdic = Cbact01cRecordFormatter.formatOutFileRecord(acct, true);
        assertEquals(107, outEbcdic.length);
        assertEquals("00000000001", EbcdicCodec.decode(outEbcdic, 0, 11));
        assertEquals("Y", EbcdicCodec.decode(outEbcdic, 11, 1));
        assertEquals(new BigDecimal("19.40"), ZonedDecimalCodec.decode(outEbcdic, 12, 12, 2));
        assertEquals("20250520  ", EbcdicCodec.decode(outEbcdic, 68, 10));
        // Zero cycle debit defaults to 2525.00 in COMP-3 (offset 90, 7 bytes)
        assertEquals(new BigDecimal("2525.00"), Comp3Codec.decode(outEbcdic, 90, 7, 2));
        assertEquals("A000000000", EbcdicCodec.decode(outEbcdic, 97, 10));

        // ARRYFILE (110 bytes, EBCDIC + 5x (12 zoned + 7 COMP-3) + 4 filler)
        byte[] arryEbcdic = Cbact01cRecordFormatter.formatArryFileRecord(acct, true);
        assertEquals(110, arryEbcdic.length);
        assertEquals("00000000001", EbcdicCodec.decode(arryEbcdic, 0, 11));
        assertEquals(new BigDecimal("19.40"), ZonedDecimalCodec.decode(arryEbcdic, 11, 12, 2));
        assertEquals(new BigDecimal("1005.00"), Comp3Codec.decode(arryEbcdic, 23, 7, 2));
        assertEquals(new BigDecimal("19.40"), ZonedDecimalCodec.decode(arryEbcdic, 30, 12, 2));
        assertEquals(new BigDecimal("1525.00"), Comp3Codec.decode(arryEbcdic, 42, 7, 2));
        assertEquals(new BigDecimal("-1025.00"), ZonedDecimalCodec.decode(arryEbcdic, 49, 12, 2));
        assertEquals(new BigDecimal("-2500.00"), Comp3Codec.decode(arryEbcdic, 61, 7, 2));
        assertEquals(new BigDecimal("0.00"), ZonedDecimalCodec.decode(arryEbcdic, 68, 12, 2));
        assertEquals(new BigDecimal("0.00"), Comp3Codec.decode(arryEbcdic, 80, 7, 2));
        assertEquals("    ", EbcdicCodec.decode(arryEbcdic, 106, 4));

        // VBRC REC1 (12 chars) & REC2 (39 chars) + IBM RDW
        String vb1 = Cbact01cRecordFormatter.formatVbrcRec1(acct);
        String vb2 = Cbact01cRecordFormatter.formatVbrcRec2(acct);
        assertEquals(12, vb1.length());
        assertEquals("00000000001Y", vb1);
        assertEquals(39, vb2.length());
        assertTrue(vb2.endsWith("2025"));

        byte[] rdw1 = Cbact01cRecordFormatter.wrapIbmRdw(EbcdicCodec.encodeFixed(vb1, 12));
        assertEquals(16, rdw1.length);
        assertEquals(0, rdw1[0]);
        assertEquals(16, rdw1[1]);
    }

    @Test
    void prtcatblFormatterSortsAndFormats40ByteReportLines() {
        List<TransactionCategoryBalanceEntity> rows = new ArrayList<>(List.of(
                new TransactionCategoryBalanceEntity(2L, "01", 2, new BigDecimal("125.50")),
                new TransactionCategoryBalanceEntity(1L, "02", 1, new BigDecimal("0.00")),
                new TransactionCategoryBalanceEntity(1L, "01", 1, new BigDecimal("19.40"))
        ));
        rows.sort(PrtcatblRecordFormatter.SORT_COMPARATOR);

        assertEquals(1L, rows.get(0).getAcctId());
        assertEquals("01", rows.get(0).getTranTypeCd());

        String line0 = PrtcatblRecordFormatter.formatReportLine(rows.get(0));
        assertEquals(40, line0.length());
        assertEquals("00000000001 01 0001 000000019.40        ", line0);

        String line2 = PrtcatblRecordFormatter.formatReportLine(rows.get(2));
        assertEquals(40, line2.length());
        assertEquals("00000000002 01 0002 000000125.50        ", line2);
    }
}
