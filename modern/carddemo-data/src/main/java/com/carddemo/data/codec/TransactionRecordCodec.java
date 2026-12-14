package com.carddemo.data.codec;

import com.carddemo.data.entity.TransactionEntity;

import java.util.Optional;

/**
 * Fixed-width codec for CVTRA05Y.cpy (TRANSACT) and CVTRA06Y.cpy (DALYTRAN) (RECLN 350).
 * Explicitly detects LOW-VALUES placeholder records such as DALYTRAN.PS.INIT.
 */
public final class TransactionRecordCodec {

    public static final int RECORD_LENGTH = 350;
    public static final int KEY_LENGTH = 16;

    private TransactionRecordCodec() {
    }

    public static boolean isLowValuesPlaceholder(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + KEY_LENGTH > bytes.length) {
            return false;
        }
        return EbcdicCodec.isLowValues(bytes, offset, KEY_LENGTH);
    }

    public static boolean isLowValuesPlaceholder(String line) {
        return EbcdicCodec.isLowValuesPlaceholder(line, KEY_LENGTH);
    }

    public static Optional<TransactionEntity> parseAsciiOrEmpty(String line) {
        if (line == null || line.isEmpty() || isLowValuesPlaceholder(line)) {
            return Optional.empty();
        }
        return Optional.of(parseAscii(line));
    }

    public static Optional<TransactionEntity> parseEbcdicOrEmpty(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length || isLowValuesPlaceholder(bytes, offset)) {
            return Optional.empty();
        }
        return Optional.of(parseEbcdic(bytes, offset));
    }

    public static TransactionEntity parseAscii(String line) {
        if (line == null || line.length() < 330) {
            throw new IllegalArgumentException("CVTRA05Y/06Y record too short: " + (line == null ? 0 : line.length()));
        }
        if (isLowValuesPlaceholder(line)) {
            throw new IllegalArgumentException("LOW-VALUES placeholder record is not a valid transaction");
        }
        TransactionEntity e = new TransactionEntity();
        e.setTranId(EbcdicCodec.sliceTrimRight(line, 0, 16));
        e.setTranTypeCd(EbcdicCodec.sliceTrimRight(line, 16, 2));
        e.setTranCatCd((int) ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 18, 4)));
        e.setTranSource(EbcdicCodec.sliceTrimRight(line, 22, 10));
        e.setTranDesc(EbcdicCodec.sliceTrimRight(line, 32, 100));
        e.setTranAmt(ZonedDecimalCodec.decode(EbcdicCodec.slice(line, 132, 11), 2));
        e.setTranMerchantId(ZonedDecimalCodec.decodeLong(EbcdicCodec.slice(line, 143, 9)));
        e.setTranMerchantName(EbcdicCodec.sliceTrimRight(line, 152, 50));
        e.setTranMerchantCity(EbcdicCodec.sliceTrimRight(line, 202, 50));
        e.setTranMerchantZip(EbcdicCodec.sliceTrimRight(line, 252, 10));
        e.setTranCardNum(EbcdicCodec.sliceTrimRight(line, 262, 16));
        e.setTranOrigTs(EbcdicCodec.sliceTrimRight(line, 278, 26));
        e.setTranProcTs(EbcdicCodec.sliceTrimRight(line, 304, 26));
        return e;
    }

    public static TransactionEntity parseEbcdic(byte[] bytes) {
        return parseEbcdic(bytes, 0);
    }

    public static TransactionEntity parseEbcdic(byte[] bytes, int offset) {
        if (bytes == null || offset < 0 || offset + RECORD_LENGTH > bytes.length) {
            throw new IllegalArgumentException("CVTRA05Y/06Y EBCDIC buffer too short");
        }
        if (isLowValuesPlaceholder(bytes, offset)) {
            throw new IllegalArgumentException("LOW-VALUES placeholder record is not a valid transaction");
        }
        TransactionEntity e = new TransactionEntity();
        e.setTranId(EbcdicCodec.decodeTrimRight(bytes, offset, 16));
        e.setTranTypeCd(EbcdicCodec.decodeTrimRight(bytes, offset + 16, 2));
        e.setTranCatCd((int) ZonedDecimalCodec.decodeLong(bytes, offset + 18, 4));
        e.setTranSource(EbcdicCodec.decodeTrimRight(bytes, offset + 22, 10));
        e.setTranDesc(EbcdicCodec.decodeTrimRight(bytes, offset + 32, 100));
        e.setTranAmt(ZonedDecimalCodec.decode(bytes, offset + 132, 11, 2));
        e.setTranMerchantId(ZonedDecimalCodec.decodeLong(bytes, offset + 143, 9));
        e.setTranMerchantName(EbcdicCodec.decodeTrimRight(bytes, offset + 152, 50));
        e.setTranMerchantCity(EbcdicCodec.decodeTrimRight(bytes, offset + 202, 50));
        e.setTranMerchantZip(EbcdicCodec.decodeTrimRight(bytes, offset + 252, 10));
        e.setTranCardNum(EbcdicCodec.decodeTrimRight(bytes, offset + 262, 16));
        e.setTranOrigTs(EbcdicCodec.decodeTrimRight(bytes, offset + 278, 26));
        e.setTranProcTs(EbcdicCodec.decodeTrimRight(bytes, offset + 304, 26));
        return e;
    }

    public static String formatAscii(TransactionEntity e) {
        StringBuilder sb = new StringBuilder(RECORD_LENGTH);
        sb.append(EbcdicCodec.padRight(e.getTranId(), 16));
        sb.append(EbcdicCodec.padRight(e.getTranTypeCd(), 2));
        sb.append(EbcdicCodec.padLeftZero(e.getTranCatCd(), 4));
        sb.append(EbcdicCodec.padRight(e.getTranSource(), 10));
        sb.append(EbcdicCodec.padRight(e.getTranDesc(), 100));
        sb.append(ZonedDecimalCodec.encode(e.getTranAmt(), 11, 2));
        sb.append(EbcdicCodec.padLeftZero(e.getTranMerchantId() == null ? 0L : e.getTranMerchantId(), 9));
        sb.append(EbcdicCodec.padRight(e.getTranMerchantName(), 50));
        sb.append(EbcdicCodec.padRight(e.getTranMerchantCity(), 50));
        sb.append(EbcdicCodec.padRight(e.getTranMerchantZip(), 10));
        sb.append(EbcdicCodec.padRight(e.getTranCardNum(), 16));
        sb.append(EbcdicCodec.padRight(e.getTranOrigTs(), 26));
        sb.append(EbcdicCodec.padRight(e.getTranProcTs(), 26));
        sb.append(" ".repeat(20));
        return sb.toString();
    }

    public static byte[] formatEbcdic(TransactionEntity e) {
        return EbcdicCodec.encodeFixed(formatAscii(e), RECORD_LENGTH);
    }
}
