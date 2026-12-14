package com.carddemo.data.codec;

import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthSummaryEntity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Parser and writer for IMS HD Reorganization Unload files (AWS.M2.CARDDEMO.IMSDATA.DBPAUTP0.dat)
 * containing PAUTSUM0 root segments (CIPAUSMY.cpy, 100 bytes) and PAUTDTL1 child segments
 * (CIPAUDTY.cpy, 200 bytes).
 *
 * <p>Each variable-length record starts with a 4-byte IBM RDW (2-byte big-endian total length + 2 zero bytes).
 * Inside the record payload:
 * <ul>
 *   <li>offset 0: segment code (0x00 = header/trailer control record, 0x01 = PAUTSUM0, 0x02 = PAUTDTL1)</li>
 *   <li>offset 2: 2-byte big-endian per-record prefix length (segment payload begins at prefixLength)</li>
 *   <li>offset 4: 2-byte big-endian segment data length</li>
 *   <li>offset 6: 8-byte EBCDIC CP037 segment name</li>
 * </ul>
 */
public final class ImsPendingAuthUnloadCodec {

    public static final String SEGMENT_SUMMARY = "PAUTSUM0";
    public static final String SEGMENT_DETAIL = "PAUTDTL1";
    public static final int SUMMARY_SEGMENT_LENGTH = 100;
    public static final int DETAIL_SEGMENT_LENGTH = 200;

    public record UnloadDataset(
            List<PendingAuthSummaryEntity> summaries,
            List<PendingAuthDetailEntity> details
    ) {
    }

    private ImsPendingAuthUnloadCodec() {
    }

    public static UnloadDataset parseUnloadFile(byte[] fileBytes) {
        if (fileBytes == null) {
            throw new IllegalArgumentException("IMS unload byte array must not be null");
        }
        List<PendingAuthSummaryEntity> summaries = new ArrayList<>();
        List<PendingAuthDetailEntity> details = new ArrayList<>();
        Long currentAcctId = null;

        int pos = 0;
        while (pos < fileBytes.length) {
            if (pos + 4 > fileBytes.length) {
                throw new IllegalArgumentException("Truncated RDW at offset " + pos);
            }
            int rdwLen = (int) BinaryCompCodec.decodeUnsigned(fileBytes, pos, 2);
            if (rdwLen < 4 || pos + rdwLen > fileBytes.length) {
                throw new IllegalArgumentException("Invalid RDW length " + rdwLen + " at offset " + pos);
            }
            int payloadStart = pos + 4;
            int payloadLen = rdwLen - 4;
            if (payloadLen >= 14) {
                int segCode = fileBytes[payloadStart] & 0xFF;
                if (segCode != 0) {
                    int prefixLen = (int) BinaryCompCodec.decodeUnsigned(fileBytes, payloadStart + 2, 2);
                    int segLen = (int) BinaryCompCodec.decodeUnsigned(fileBytes, payloadStart + 4, 2);
                    String segName = EbcdicCodec.decodeTrimRight(fileBytes, payloadStart + 6, 8);
                    int dataOffset = payloadStart + prefixLen;
                    if (dataOffset + segLen > pos + rdwLen) {
                        throw new IllegalArgumentException(
                                "IMS segment " + segName + " overflows RDW at offset " + pos);
                    }
                    if (SEGMENT_SUMMARY.equals(segName)) {
                        if (isBlankOrLowValuesKey(fileBytes, dataOffset, 6)) {
                            currentAcctId = null;
                        } else {
                            PendingAuthSummaryEntity summary = parseSummarySegment(fileBytes, dataOffset, segLen);
                            summaries.add(summary);
                            currentAcctId = summary.getAcctId();
                        }
                    } else if (SEGMENT_DETAIL.equals(segName)) {
                        if (currentAcctId == null) {
                            throw new IllegalStateException("Encountered PAUTDTL1 before any PAUTSUM0 root segment");
                        }
                        details.add(parseDetailSegment(currentAcctId, fileBytes, dataOffset, segLen));
                    }
                }
            }
            pos += rdwLen;
        }
        return new UnloadDataset(summaries, details);
    }

    public static PendingAuthSummaryEntity parseSummarySegment(byte[] bytes, int offset, int length) {
        if (bytes == null || offset < 0 || length < 66 || offset + length > bytes.length) {
            throw new IllegalArgumentException("PAUTSUM0 segment buffer too short");
        }
        PendingAuthSummaryEntity e = new PendingAuthSummaryEntity();
        e.setAcctId(Comp3Codec.decodeLong(bytes, offset, 6));
        e.setCustId(ZonedDecimalCodec.decodeLong(bytes, offset + 6, 9));
        e.setAuthStatus(cleanString(EbcdicCodec.decode(bytes, offset + 15, 1), true));
        e.setAcctStatus(cleanString(EbcdicCodec.decodeTrimRight(bytes, offset + 16, 10), false));
        e.setCreditLimit(Comp3Codec.decode(bytes, offset + 26, 6, 2));
        e.setCashLimit(Comp3Codec.decode(bytes, offset + 32, 6, 2));
        e.setCreditBalance(Comp3Codec.decode(bytes, offset + 38, 6, 2));
        e.setCashBalance(Comp3Codec.decode(bytes, offset + 44, 6, 2));
        e.setApprovedAuthCnt((int) BinaryCompCodec.decodeSigned(bytes, offset + 50, 2));
        e.setDeclinedAuthCnt((int) BinaryCompCodec.decodeSigned(bytes, offset + 52, 2));
        e.setApprovedAuthAmt(Comp3Codec.decode(bytes, offset + 54, 6, 2));
        e.setDeclinedAuthAmt(Comp3Codec.decode(bytes, offset + 60, 6, 2));
        return e;
    }

    public static byte[] formatSummarySegment(PendingAuthSummaryEntity e) {
        byte[] buf = new byte[SUMMARY_SEGMENT_LENGTH];
        Arrays.fill(buf, EbcdicCodec.SPACE_BYTE);
        copy(Comp3Codec.encode(java.math.BigDecimal.valueOf(e.getAcctId()), 11, 0), buf, 0);
        copy(ZonedDecimalCodec.encodeUnsignedEbcdic(e.getCustId(), 9), buf, 6);
        EbcdicCodec.writeFixed(buf, 15, 1, e.getAuthStatus());
        EbcdicCodec.writeFixed(buf, 16, 10, e.getAcctStatus());
        copy(Comp3Codec.encode(e.getCreditLimit(), 11, 2), buf, 26);
        copy(Comp3Codec.encode(e.getCashLimit(), 11, 2), buf, 32);
        copy(Comp3Codec.encode(e.getCreditBalance(), 11, 2), buf, 38);
        copy(Comp3Codec.encode(e.getCashBalance(), 11, 2), buf, 44);
        copy(BinaryCompCodec.encode(e.getApprovedAuthCnt() == null ? 0 : e.getApprovedAuthCnt(), 2), buf, 50);
        copy(BinaryCompCodec.encode(e.getDeclinedAuthCnt() == null ? 0 : e.getDeclinedAuthCnt(), 2), buf, 52);
        copy(Comp3Codec.encode(e.getApprovedAuthAmt(), 11, 2), buf, 54);
        copy(Comp3Codec.encode(e.getDeclinedAuthAmt(), 11, 2), buf, 60);
        return buf;
    }

    public static PendingAuthDetailEntity parseDetailSegment(long acctId, byte[] bytes, int offset, int length) {
        if (bytes == null || offset < 0 || length < 183 || offset + length > bytes.length) {
            throw new IllegalArgumentException("PAUTDTL1 segment buffer too short");
        }
        PendingAuthDetailEntity e = new PendingAuthDetailEntity();
        e.setAcctId(acctId);
        e.setAuthDate9c((int) Comp3Codec.decodeLong(bytes, offset, 3));
        e.setAuthTime9c((int) Comp3Codec.decodeLong(bytes, offset + 3, 5));
        e.setAuthOrigDate(EbcdicCodec.decodeTrimRight(bytes, offset + 8, 6));
        e.setAuthOrigTime(EbcdicCodec.decodeTrimRight(bytes, offset + 14, 6));
        e.setCardNum(EbcdicCodec.decodeTrimRight(bytes, offset + 20, 16));
        e.setAuthType(EbcdicCodec.decodeTrimRight(bytes, offset + 36, 4));
        e.setCardExpiryDate(EbcdicCodec.decodeTrimRight(bytes, offset + 40, 4));
        e.setMessageType(EbcdicCodec.decodeTrimRight(bytes, offset + 44, 6));
        e.setMessageSource(EbcdicCodec.decodeTrimRight(bytes, offset + 50, 6));
        e.setAuthIdCode(EbcdicCodec.decodeTrimRight(bytes, offset + 56, 6));
        e.setAuthRespCode(EbcdicCodec.decodeTrimRight(bytes, offset + 62, 2));
        e.setAuthRespReason(EbcdicCodec.decodeTrimRight(bytes, offset + 64, 4));
        e.setProcessingCode(EbcdicCodec.decodeTrimRight(bytes, offset + 68, 6));
        e.setTransactionAmt(Comp3Codec.decode(bytes, offset + 74, 7, 2));
        e.setApprovedAmt(Comp3Codec.decode(bytes, offset + 81, 7, 2));
        e.setMerchantCategoryCode(EbcdicCodec.decodeTrimRight(bytes, offset + 88, 4));
        e.setAcquirerCountryCode(EbcdicCodec.decodeTrimRight(bytes, offset + 92, 3));
        e.setPosEntryMode(parsePosEntryMode(bytes, offset + 95, 2));
        e.setMerchantId(EbcdicCodec.decodeTrimRight(bytes, offset + 97, 15));
        e.setMerchantName(EbcdicCodec.decodeTrimRight(bytes, offset + 112, 22));
        e.setMerchantCity(EbcdicCodec.decodeTrimRight(bytes, offset + 134, 13));
        e.setMerchantState(EbcdicCodec.decodeTrimRight(bytes, offset + 147, 2));
        e.setMerchantZip(EbcdicCodec.decodeTrimRight(bytes, offset + 149, 9));
        e.setTransactionId(cleanString(EbcdicCodec.decodeTrimRight(bytes, offset + 158, 15), false));
        e.setMatchStatus(cleanString(EbcdicCodec.decodeTrimRight(bytes, offset + 173, 1), false));
        e.setAuthFraud(cleanString(EbcdicCodec.decodeTrimRight(bytes, offset + 174, 1), false));
        e.setFraudRptDate(cleanString(EbcdicCodec.decodeTrimRight(bytes, offset + 175, 8), false));
        return e;
    }

    public static byte[] formatDetailSegment(PendingAuthDetailEntity e) {
        byte[] buf = new byte[DETAIL_SEGMENT_LENGTH];
        Arrays.fill(buf, EbcdicCodec.SPACE_BYTE);
        copy(Comp3Codec.encode(java.math.BigDecimal.valueOf(e.getAuthDate9c()), 5, 0), buf, 0);
        copy(Comp3Codec.encode(java.math.BigDecimal.valueOf(e.getAuthTime9c()), 9, 0), buf, 3);
        EbcdicCodec.writeFixed(buf, 8, 6, e.getAuthOrigDate());
        EbcdicCodec.writeFixed(buf, 14, 6, e.getAuthOrigTime());
        EbcdicCodec.writeFixed(buf, 20, 16, e.getCardNum());
        EbcdicCodec.writeFixed(buf, 36, 4, e.getAuthType());
        EbcdicCodec.writeFixed(buf, 40, 4, e.getCardExpiryDate());
        EbcdicCodec.writeFixed(buf, 44, 6, e.getMessageType());
        EbcdicCodec.writeFixed(buf, 50, 6, e.getMessageSource());
        EbcdicCodec.writeFixed(buf, 56, 6, e.getAuthIdCode());
        EbcdicCodec.writeFixed(buf, 62, 2, e.getAuthRespCode());
        EbcdicCodec.writeFixed(buf, 64, 4, e.getAuthRespReason());
        EbcdicCodec.writeFixed(buf, 68, 6, EbcdicCodec.padLeftZero(e.getProcessingCode(), 6));
        copy(Comp3Codec.encode(e.getTransactionAmt(), 12, 2), buf, 74);
        copy(Comp3Codec.encode(e.getApprovedAmt(), 12, 2), buf, 81);
        EbcdicCodec.writeFixed(buf, 88, 4, e.getMerchantCategoryCode());
        EbcdicCodec.writeFixed(buf, 92, 3, e.getAcquirerCountryCode());
        copy(ZonedDecimalCodec.encodeUnsignedEbcdic(e.getPosEntryMode() == null ? 0 : e.getPosEntryMode(), 2), buf, 95);
        EbcdicCodec.writeFixed(buf, 97, 15, e.getMerchantId());
        EbcdicCodec.writeFixed(buf, 112, 22, e.getMerchantName());
        EbcdicCodec.writeFixed(buf, 134, 13, e.getMerchantCity());
        EbcdicCodec.writeFixed(buf, 147, 2, e.getMerchantState());
        EbcdicCodec.writeFixed(buf, 149, 9, e.getMerchantZip());
        EbcdicCodec.writeFixed(buf, 158, 15, e.getTransactionId());
        EbcdicCodec.writeFixed(buf, 173, 1, e.getMatchStatus());
        EbcdicCodec.writeFixed(buf, 174, 1, e.getAuthFraud());
        EbcdicCodec.writeFixed(buf, 175, 8, e.getFraudRptDate());
        return buf;
    }

    private static boolean isBlankOrLowValuesKey(byte[] bytes, int offset, int length) {
        for (int i = offset; i < offset + length; i++) {
            byte b = bytes[i];
            if (b != EbcdicCodec.SPACE_BYTE && b != EbcdicCodec.LOW_VALUES_BYTE) {
                return false;
            }
        }
        return true;
    }

    private static String cleanString(String value, boolean keepSingleSpace) {
        if (value == null) {
            return keepSingleSpace ? " " : "";
        }
        String replaced = value.replace('\u0000', ' ');
        if (keepSingleSpace) {
            return replaced.isEmpty() ? " " : replaced;
        }
        return EbcdicCodec.trimRight(replaced);
    }

    private static int parsePosEntryMode(byte[] bytes, int offset, int length) {
        String s = EbcdicCodec.decodeTrimRight(bytes, offset, length);
        if (s.isEmpty()) {
            return 0;
        }
        return (int) ZonedDecimalCodec.decodeLong(s);
    }

    private static void copy(byte[] src, byte[] dst, int dstOffset) {
        System.arraycopy(src, 0, dst, dstOffset, src.length);
    }
}
