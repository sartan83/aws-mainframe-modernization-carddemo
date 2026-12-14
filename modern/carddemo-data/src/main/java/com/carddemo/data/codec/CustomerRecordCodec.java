package com.carddemo.data.codec;

import com.carddemo.data.entity.CustomerEntity;

/**
 * Fixed-width codec for CVCUS01Y.cpy / CUSTREC.cpy (RECLN 500).
 */
public final class CustomerRecordCodec {

    public static final int RECORD_LENGTH = 500;

    private CustomerRecordCodec() {
    }

    public static CustomerEntity parseAscii(String line) {
        if (line == null || line.length() < 332) {
            throw new IllegalArgumentException("CVCUS01Y record too short: " + (line == null ? 0 : line.length()));
        }
        CustomerEntity e = new CustomerEntity();
        e.setCustId(ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 0, 9)));
        e.setFirstName(EbcdicCodec.sliceTrimRight(line, 9, 25));
        e.setMiddleName(EbcdicCodec.sliceTrimRight(line, 34, 25));
        e.setLastName(EbcdicCodec.sliceTrimRight(line, 59, 25));
        e.setAddrLine1(EbcdicCodec.sliceTrimRight(line, 84, 50));
        e.setAddrLine2(EbcdicCodec.sliceTrimRight(line, 134, 50));
        e.setAddrLine3(EbcdicCodec.sliceTrimRight(line, 184, 50));
        e.setAddrStateCd(EbcdicCodec.sliceTrimRight(line, 234, 2));
        e.setAddrCountryCd(EbcdicCodec.sliceTrimRight(line, 236, 3));
        e.setAddrZip(EbcdicCodec.sliceTrimRight(line, 239, 10));
        e.setPhoneNum1(EbcdicCodec.sliceTrimRight(line, 249, 15));
        e.setPhoneNum2(EbcdicCodec.sliceTrimRight(line, 264, 15));
        e.setSsn(EbcdicCodec.sliceTrimRight(line, 279, 9));
        e.setGovtIssuedId(EbcdicCodec.sliceTrimRight(line, 288, 20));
        e.setDobYyyyMmDd(EbcdicCodec.sliceTrimRight(line, 308, 10));
        e.setEftAccountId(EbcdicCodec.sliceTrimRight(line, 318, 10));
        e.setPriCardHolderInd(EbcdicCodec.slice(line, 328, 1));
        e.setFicoCreditScore((int) ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 329, 3)));
        return e;
    }

    public static CustomerEntity parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static CustomerEntity parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CVCUS01Y EBCDIC buffer too short");
        }
        return parseAscii(EbcdicCodec.decode(bytes, offset, RECORD_LENGTH));
    }

    public static String formatAscii(CustomerEntity e) {
        StringBuilder sb = new StringBuilder(RECORD_LENGTH);
        sb.append(EbcdicCodec.padLeftZero(e.getCustId(), 9));
        sb.append(EbcdicCodec.padRight(e.getFirstName(), 25));
        sb.append(EbcdicCodec.padRight(e.getMiddleName(), 25));
        sb.append(EbcdicCodec.padRight(e.getLastName(), 25));
        sb.append(EbcdicCodec.padRight(e.getAddrLine1(), 50));
        sb.append(EbcdicCodec.padRight(e.getAddrLine2(), 50));
        sb.append(EbcdicCodec.padRight(e.getAddrLine3(), 50));
        sb.append(EbcdicCodec.padRight(e.getAddrStateCd(), 2));
        sb.append(EbcdicCodec.padRight(e.getAddrCountryCd(), 3));
        sb.append(EbcdicCodec.padRight(e.getAddrZip(), 10));
        sb.append(EbcdicCodec.padRight(e.getPhoneNum1(), 15));
        sb.append(EbcdicCodec.padRight(e.getPhoneNum2(), 15));
        sb.append(EbcdicCodec.padLeftZero(e.getSsn(), 9));
        sb.append(EbcdicCodec.padRight(e.getGovtIssuedId(), 20));
        sb.append(EbcdicCodec.padRight(e.getDobYyyyMmDd(), 10));
        sb.append(EbcdicCodec.padRight(e.getEftAccountId(), 10));
        sb.append(EbcdicCodec.padRight(e.getPriCardHolderInd(), 1));
        sb.append(EbcdicCodec.padLeftZero(e.getFicoCreditScore() == null ? 0 : e.getFicoCreditScore(), 3));
        sb.append(" ".repeat(168));
        return sb.toString();
    }

    public static byte[] formatEbcdic(CustomerEntity e) {
        return EbcdicCodec.encodeFixed(formatAscii(e), RECORD_LENGTH);
    }
}
