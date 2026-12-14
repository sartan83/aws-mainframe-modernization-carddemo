package com.carddemo.data.codec;

import com.carddemo.data.entity.AccountEntity;

/**
 * Fixed-width codec for CVACT01Y.cpy (RECLN 300).
 */
public final class AccountRecordCodec {

    public static final int RECORD_LENGTH = 300;

    private AccountRecordCodec() {
    }

    public static AccountEntity parseAscii(String line) {
        if (line == null || line.length() < 122) {
            throw new IllegalArgumentException("CVACT01Y record too short: " + (line == null ? 0 : line.length()));
        }
        AccountEntity e = new AccountEntity();
        e.setAcctId(ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 0, 11)));
        e.setActiveStatus(EbcdicCodec.slice(line, 11, 1));
        e.setCurrBal(ZonedDecimalCodec.decode(EbcdicCodec.slice(line, 12, 12), 2));
        e.setCreditLimit(ZonedDecimalCodec.decode(EbcdicCodec.slice(line, 24, 12), 2));
        e.setCashCreditLimit(ZonedDecimalCodec.decode(EbcdicCodec.slice(line, 36, 12), 2));
        e.setOpenDate(EbcdicCodec.sliceTrimRight(line, 48, 10));
        e.setExpirationDate(EbcdicCodec.sliceTrimRight(line, 58, 10));
        e.setReissueDate(EbcdicCodec.sliceTrimRight(line, 68, 10));
        e.setCurrCycCredit(ZonedDecimalCodec.decode(EbcdicCodec.slice(line, 78, 12), 2));
        e.setCurrCycDebit(ZonedDecimalCodec.decode(EbcdicCodec.slice(line, 90, 12), 2));
        e.setAddrZip(EbcdicCodec.sliceTrimRight(line, 102, 10));
        e.setGroupId(EbcdicCodec.sliceTrimRight(line, 112, 10));
        return e;
    }

    public static AccountEntity parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static AccountEntity parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CVACT01Y EBCDIC buffer too short");
        }
        AccountEntity e = new AccountEntity();
        e.setAcctId(ZonedDecimalCodec.decodeLong(bytes, offset, 11));
        e.setActiveStatus(EbcdicCodec.decode(bytes, offset + 11, 1));
        e.setCurrBal(ZonedDecimalCodec.decode(bytes, offset + 12, 12, 2));
        e.setCreditLimit(ZonedDecimalCodec.decode(bytes, offset + 24, 12, 2));
        e.setCashCreditLimit(ZonedDecimalCodec.decode(bytes, offset + 36, 12, 2));
        e.setOpenDate(EbcdicCodec.decodeTrimRight(bytes, offset + 48, 10));
        e.setExpirationDate(EbcdicCodec.decodeTrimRight(bytes, offset + 58, 10));
        e.setReissueDate(EbcdicCodec.decodeTrimRight(bytes, offset + 68, 10));
        e.setCurrCycCredit(ZonedDecimalCodec.decode(bytes, offset + 78, 12, 2));
        e.setCurrCycDebit(ZonedDecimalCodec.decode(bytes, offset + 90, 12, 2));
        e.setAddrZip(EbcdicCodec.decodeTrimRight(bytes, offset + 102, 10));
        e.setGroupId(EbcdicCodec.decodeTrimRight(bytes, offset + 112, 10));
        return e;
    }

    public static String formatAscii(AccountEntity e) {
        StringBuilder sb = new StringBuilder(RECORD_LENGTH);
        sb.append(EbcdicCodec.padLeftZero(e.getAcctId(), 11));
        sb.append(EbcdicCodec.padRight(e.getActiveStatus(), 1));
        sb.append(ZonedDecimalCodec.encode(e.getCurrBal(), 12, 2));
        sb.append(ZonedDecimalCodec.encode(e.getCreditLimit(), 12, 2));
        sb.append(ZonedDecimalCodec.encode(e.getCashCreditLimit(), 12, 2));
        sb.append(EbcdicCodec.padRight(e.getOpenDate(), 10));
        sb.append(EbcdicCodec.padRight(e.getExpirationDate(), 10));
        sb.append(EbcdicCodec.padRight(e.getReissueDate(), 10));
        sb.append(ZonedDecimalCodec.encode(e.getCurrCycCredit(), 12, 2));
        sb.append(ZonedDecimalCodec.encode(e.getCurrCycDebit(), 12, 2));
        sb.append(EbcdicCodec.padRight(e.getAddrZip(), 10));
        sb.append(EbcdicCodec.padRight(e.getGroupId(), 10));
        sb.append(" ".repeat(178));
        return sb.toString();
    }

    public static byte[] formatEbcdic(AccountEntity e) {
        return EbcdicCodec.encodeFixed(formatAscii(e), RECORD_LENGTH);
    }
}
