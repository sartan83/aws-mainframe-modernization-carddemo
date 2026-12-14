package com.carddemo.data.codec;

import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.TransactionEntity;

import java.util.Arrays;

/**
 * Binary EBCDIC fixed-width codec for CVEXPORT.cpy (RECLN 500, multi-record REDEFINES layout
 * with COMP binary and COMP-3 packed decimal fields).
 */
public final class ExportRecordCodec {

    public static final int RECORD_LENGTH = 500;
    public static final int HEADER_LENGTH = 40;

    public static final String TYPE_CUSTOMER = "C";
    public static final String TYPE_ACCOUNT = "A";
    public static final String TYPE_TRANSACTION = "T";
    public static final String TYPE_CARD_XREF = "X";
    public static final String TYPE_CARD = "D";

    public record ExportRecord(
            String recType,
            String timestamp,
            long sequenceNum,
            String branchId,
            String regionCode,
            CustomerEntity customer,
            AccountEntity account,
            TransactionEntity transaction,
            CardXrefEntity cardXref,
            CardEntity card
    ) {
        public static ExportRecord ofCustomer(String ts, long seq, String branchId, String regionCode, CustomerEntity c) {
            return new ExportRecord(TYPE_CUSTOMER, ts, seq, branchId, regionCode, c, null, null, null, null);
        }

        public static ExportRecord ofAccount(String ts, long seq, String branchId, String regionCode, AccountEntity a) {
            return new ExportRecord(TYPE_ACCOUNT, ts, seq, branchId, regionCode, null, a, null, null, null);
        }

        public static ExportRecord ofTransaction(String ts, long seq, String branchId, String regionCode, TransactionEntity t) {
            return new ExportRecord(TYPE_TRANSACTION, ts, seq, branchId, regionCode, null, null, t, null, null);
        }

        public static ExportRecord ofCardXref(String ts, long seq, String branchId, String regionCode, CardXrefEntity x) {
            return new ExportRecord(TYPE_CARD_XREF, ts, seq, branchId, regionCode, null, null, null, x, null);
        }

        public static ExportRecord ofCard(String ts, long seq, String branchId, String regionCode, CardEntity d) {
            return new ExportRecord(TYPE_CARD, ts, seq, branchId, regionCode, null, null, null, null, d);
        }
    }

    private ExportRecordCodec() {
    }

    public static ExportRecord parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static ExportRecord parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CVEXPORT EBCDIC buffer too short");
        }
        String recType = EbcdicCodec.decode(bytes, offset, 1);
        String timestamp = EbcdicCodec.decodeTrimRight(bytes, offset + 1, 26);
        long sequenceNum = BinaryCompCodec.decodeUnsigned(bytes, offset + 27, 4);
        String branchId = EbcdicCodec.decodeTrimRight(bytes, offset + 31, 4);
        String regionCode = EbcdicCodec.decodeTrimRight(bytes, offset + 35, 5);
        int d = offset + HEADER_LENGTH;

        return switch (recType) {
            case TYPE_CUSTOMER -> ExportRecord.ofCustomer(timestamp, sequenceNum, branchId, regionCode, parseCustomer(bytes, d));
            case TYPE_ACCOUNT -> ExportRecord.ofAccount(timestamp, sequenceNum, branchId, regionCode, parseAccount(bytes, d));
            case TYPE_TRANSACTION -> ExportRecord.ofTransaction(timestamp, sequenceNum, branchId, regionCode, parseTransaction(bytes, d));
            case TYPE_CARD_XREF -> ExportRecord.ofCardXref(timestamp, sequenceNum, branchId, regionCode, parseCardXref(bytes, d));
            case TYPE_CARD -> ExportRecord.ofCard(timestamp, sequenceNum, branchId, regionCode, parseCard(bytes, d));
            default -> throw new IllegalArgumentException("Unknown CVEXPORT record type: '" + recType + "'");
        };
    }

    public static byte[] formatEbcdic(ExportRecord record) {
        byte[] buf = new byte[RECORD_LENGTH];
        Arrays.fill(buf, EbcdicCodec.SPACE_BYTE);
        EbcdicCodec.writeFixed(buf, 0, 1, record.recType());
        EbcdicCodec.writeFixed(buf, 1, 26, record.timestamp());
        copy(BinaryCompCodec.encode(record.sequenceNum(), 4), buf, 27);
        EbcdicCodec.writeFixed(buf, 31, 4, record.branchId());
        EbcdicCodec.writeFixed(buf, 35, 5, record.regionCode());

        int d = HEADER_LENGTH;
        switch (record.recType()) {
            case TYPE_CUSTOMER -> writeCustomer(record.customer(), buf, d);
            case TYPE_ACCOUNT -> writeAccount(record.account(), buf, d);
            case TYPE_TRANSACTION -> writeTransaction(record.transaction(), buf, d);
            case TYPE_CARD_XREF -> writeCardXref(record.cardXref(), buf, d);
            case TYPE_CARD -> writeCard(record.card(), buf, d);
            default -> throw new IllegalArgumentException("Unknown CVEXPORT record type: '" + record.recType() + "'");
        }
        return buf;
    }

    private static CustomerEntity parseCustomer(byte[] b, int d) {
        CustomerEntity c = new CustomerEntity();
        c.setCustId(BinaryCompCodec.decodeUnsigned(b, d, 4));
        c.setFirstName(EbcdicCodec.decodeTrimRight(b, d + 4, 25));
        c.setMiddleName(EbcdicCodec.decodeTrimRight(b, d + 29, 25));
        c.setLastName(EbcdicCodec.decodeTrimRight(b, d + 54, 25));
        c.setAddrLine1(EbcdicCodec.decodeTrimRight(b, d + 79, 50));
        c.setAddrLine2(EbcdicCodec.decodeTrimRight(b, d + 129, 50));
        c.setAddrLine3(EbcdicCodec.decodeTrimRight(b, d + 179, 50));
        c.setAddrStateCd(EbcdicCodec.decodeTrimRight(b, d + 229, 2));
        c.setAddrCountryCd(EbcdicCodec.decodeTrimRight(b, d + 231, 3));
        c.setAddrZip(EbcdicCodec.decodeTrimRight(b, d + 234, 10));
        c.setPhoneNum1(EbcdicCodec.decodeTrimRight(b, d + 244, 15));
        c.setPhoneNum2(EbcdicCodec.decodeTrimRight(b, d + 259, 15));
        c.setSsn(EbcdicCodec.decodeTrimRight(b, d + 274, 9));
        c.setGovtIssuedId(EbcdicCodec.decodeTrimRight(b, d + 283, 20));
        c.setDobYyyyMmDd(EbcdicCodec.decodeTrimRight(b, d + 303, 10));
        c.setEftAccountId(EbcdicCodec.decodeTrimRight(b, d + 313, 10));
        c.setPriCardHolderInd(EbcdicCodec.decode(b, d + 323, 1));
        c.setFicoCreditScore((int) Comp3Codec.decodeLong(b, d + 324, 2));
        return c;
    }

    private static void writeCustomer(CustomerEntity c, byte[] buf, int d) {
        copy(BinaryCompCodec.encode(c.getCustId(), 4), buf, d);
        EbcdicCodec.writeFixed(buf, d + 4, 25, c.getFirstName());
        EbcdicCodec.writeFixed(buf, d + 29, 25, c.getMiddleName());
        EbcdicCodec.writeFixed(buf, d + 54, 25, c.getLastName());
        EbcdicCodec.writeFixed(buf, d + 79, 50, c.getAddrLine1());
        EbcdicCodec.writeFixed(buf, d + 129, 50, c.getAddrLine2());
        EbcdicCodec.writeFixed(buf, d + 179, 50, c.getAddrLine3());
        EbcdicCodec.writeFixed(buf, d + 229, 2, c.getAddrStateCd());
        EbcdicCodec.writeFixed(buf, d + 231, 3, c.getAddrCountryCd());
        EbcdicCodec.writeFixed(buf, d + 234, 10, c.getAddrZip());
        EbcdicCodec.writeFixed(buf, d + 244, 15, c.getPhoneNum1());
        EbcdicCodec.writeFixed(buf, d + 259, 15, c.getPhoneNum2());
        EbcdicCodec.writeFixed(buf, d + 274, 9, EbcdicCodec.padLeftZero(c.getSsn(), 9));
        EbcdicCodec.writeFixed(buf, d + 283, 20, c.getGovtIssuedId());
        EbcdicCodec.writeFixed(buf, d + 303, 10, c.getDobYyyyMmDd());
        EbcdicCodec.writeFixed(buf, d + 313, 10, c.getEftAccountId());
        EbcdicCodec.writeFixed(buf, d + 323, 1, c.getPriCardHolderInd());
        copy(Comp3Codec.encodeUnsigned(c.getFicoCreditScore() == null ? 0 : c.getFicoCreditScore(), 3), buf, d + 324);
    }

    private static AccountEntity parseAccount(byte[] b, int d) {
        AccountEntity a = new AccountEntity();
        a.setAcctId(ZonedDecimalCodec.decodeLong(b, d, 11));
        a.setActiveStatus(EbcdicCodec.decode(b, d + 11, 1));
        a.setCurrBal(Comp3Codec.decode(b, d + 12, 7, 2));
        a.setCreditLimit(ZonedDecimalCodec.decode(b, d + 19, 12, 2));
        a.setCashCreditLimit(Comp3Codec.decode(b, d + 31, 7, 2));
        a.setOpenDate(EbcdicCodec.decodeTrimRight(b, d + 38, 10));
        a.setExpirationDate(EbcdicCodec.decodeTrimRight(b, d + 48, 10));
        a.setReissueDate(EbcdicCodec.decodeTrimRight(b, d + 58, 10));
        a.setCurrCycCredit(ZonedDecimalCodec.decode(b, d + 68, 12, 2));
        a.setCurrCycDebit(BinaryCompCodec.decodeBigDecimal(b, d + 80, 8, 2));
        a.setAddrZip(EbcdicCodec.decodeTrimRight(b, d + 88, 10));
        a.setGroupId(EbcdicCodec.decodeTrimRight(b, d + 98, 10));
        return a;
    }

    private static void writeAccount(AccountEntity a, byte[] buf, int d) {
        copy(ZonedDecimalCodec.encodeUnsignedEbcdic(a.getAcctId(), 11), buf, d);
        EbcdicCodec.writeFixed(buf, d + 11, 1, a.getActiveStatus());
        copy(Comp3Codec.encode(a.getCurrBal(), 12, 2), buf, d + 12);
        copy(ZonedDecimalCodec.encodeEbcdic(a.getCreditLimit(), 12, 2), buf, d + 19);
        copy(Comp3Codec.encode(a.getCashCreditLimit(), 12, 2), buf, d + 31);
        EbcdicCodec.writeFixed(buf, d + 38, 10, a.getOpenDate());
        EbcdicCodec.writeFixed(buf, d + 48, 10, a.getExpirationDate());
        EbcdicCodec.writeFixed(buf, d + 58, 10, a.getReissueDate());
        copy(ZonedDecimalCodec.encodeEbcdic(a.getCurrCycCredit(), 12, 2), buf, d + 68);
        copy(BinaryCompCodec.encodeBigDecimal(a.getCurrCycDebit(), 8, 2), buf, d + 80);
        EbcdicCodec.writeFixed(buf, d + 88, 10, a.getAddrZip());
        EbcdicCodec.writeFixed(buf, d + 98, 10, a.getGroupId());
    }

    private static TransactionEntity parseTransaction(byte[] b, int d) {
        TransactionEntity t = new TransactionEntity();
        t.setTranId(EbcdicCodec.decodeTrimRight(b, d, 16));
        t.setTranTypeCd(EbcdicCodec.decodeTrimRight(b, d + 16, 2));
        t.setTranCatCd((int) ZonedDecimalCodec.decodeLong(b, d + 18, 4));
        t.setTranSource(EbcdicCodec.decodeTrimRight(b, d + 22, 10));
        t.setTranDesc(EbcdicCodec.decodeTrimRight(b, d + 32, 100));
        t.setTranAmt(Comp3Codec.decode(b, d + 132, 6, 2));
        t.setTranMerchantId(BinaryCompCodec.decodeUnsigned(b, d + 138, 4));
        t.setTranMerchantName(EbcdicCodec.decodeTrimRight(b, d + 142, 50));
        t.setTranMerchantCity(EbcdicCodec.decodeTrimRight(b, d + 192, 50));
        t.setTranMerchantZip(EbcdicCodec.decodeTrimRight(b, d + 242, 10));
        t.setTranCardNum(EbcdicCodec.decodeTrimRight(b, d + 252, 16));
        t.setTranOrigTs(EbcdicCodec.decodeTrimRight(b, d + 268, 26));
        t.setTranProcTs(EbcdicCodec.decodeTrimRight(b, d + 294, 26));
        return t;
    }

    private static void writeTransaction(TransactionEntity t, byte[] buf, int d) {
        EbcdicCodec.writeFixed(buf, d, 16, t.getTranId());
        EbcdicCodec.writeFixed(buf, d + 16, 2, t.getTranTypeCd());
        copy(ZonedDecimalCodec.encodeUnsignedEbcdic(t.getTranCatCd(), 4), buf, d + 18);
        EbcdicCodec.writeFixed(buf, d + 22, 10, t.getTranSource());
        EbcdicCodec.writeFixed(buf, d + 32, 100, t.getTranDesc());
        copy(Comp3Codec.encode(t.getTranAmt(), 11, 2), buf, d + 132);
        copy(BinaryCompCodec.encode(t.getTranMerchantId() == null ? 0L : t.getTranMerchantId(), 4), buf, d + 138);
        EbcdicCodec.writeFixed(buf, d + 142, 50, t.getTranMerchantName());
        EbcdicCodec.writeFixed(buf, d + 192, 50, t.getTranMerchantCity());
        EbcdicCodec.writeFixed(buf, d + 242, 10, t.getTranMerchantZip());
        EbcdicCodec.writeFixed(buf, d + 252, 16, t.getTranCardNum());
        EbcdicCodec.writeFixed(buf, d + 268, 26, t.getTranOrigTs());
        EbcdicCodec.writeFixed(buf, d + 294, 26, t.getTranProcTs());
    }

    private static CardXrefEntity parseCardXref(byte[] b, int d) {
        return new CardXrefEntity(
                EbcdicCodec.decodeTrimRight(b, d, 16),
                ZonedDecimalCodec.decodeLong(b, d + 16, 9),
                BinaryCompCodec.decodeSigned(b, d + 25, 8)
        );
    }

    private static void writeCardXref(CardXrefEntity x, byte[] buf, int d) {
        EbcdicCodec.writeFixed(buf, d, 16, x.getCardNum());
        copy(ZonedDecimalCodec.encodeUnsignedEbcdic(x.getCustId(), 9), buf, d + 16);
        copy(BinaryCompCodec.encode(x.getAcctId(), 8), buf, d + 25);
    }

    private static CardEntity parseCard(byte[] b, int d) {
        return new CardEntity(
                EbcdicCodec.decodeTrimRight(b, d, 16),
                BinaryCompCodec.decodeSigned(b, d + 16, 8),
                (int) BinaryCompCodec.decodeUnsigned(b, d + 24, 2),
                EbcdicCodec.decodeTrimRight(b, d + 26, 50),
                EbcdicCodec.decodeTrimRight(b, d + 76, 10),
                EbcdicCodec.decode(b, d + 86, 1)
        );
    }

    private static void writeCard(CardEntity c, byte[] buf, int d) {
        EbcdicCodec.writeFixed(buf, d, 16, c.getCardNum());
        copy(BinaryCompCodec.encode(c.getAcctId(), 8), buf, d + 16);
        copy(BinaryCompCodec.encode(c.getCvvCd() == null ? 0 : c.getCvvCd(), 2), buf, d + 24);
        EbcdicCodec.writeFixed(buf, d + 26, 50, c.getEmbossedName());
        EbcdicCodec.writeFixed(buf, d + 76, 10, c.getExpirationDate());
        EbcdicCodec.writeFixed(buf, d + 86, 1, c.getActiveStatus());
    }

    private static void copy(byte[] src, byte[] dst, int dstOffset) {
        System.arraycopy(src, 0, dst, dstOffset, src.length);
    }
}
