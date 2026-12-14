package com.carddemo.batch.posting.model;

import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.TransactionEntity;

/**
 * Rejected daily transaction record ({@code DALYREJS}, LRECL=430):
 * 350-byte original transaction record + 80-byte validation trailer
 * ({@code PIC 9(04)} fail reason code + {@code PIC X(76)} fail reason description).
 */
public record RejectedTransaction(
        TransactionEntity transaction,
        String rawTransactionRecord,
        int failReasonCode,
        String failReasonDescription) {

    public static final int RECORD_LENGTH = 430;
    public static final int TRAILER_LENGTH = 80;
    public static final int REASON_CODE_LENGTH = 4;
    public static final int REASON_DESC_LENGTH = 76;

    public String formatTrailer() {
        return EbcdicCodec.padLeftZero(failReasonCode, REASON_CODE_LENGTH)
                + EbcdicCodec.padRight(failReasonDescription, REASON_DESC_LENGTH);
    }

    public String formatAscii() {
        String tranPart = rawTransactionRecord != null
                ? EbcdicCodec.padRight(rawTransactionRecord, TransactionRecordCodec.RECORD_LENGTH)
                : TransactionRecordCodec.formatAscii(transaction);
        return tranPart + formatTrailer();
    }
}
