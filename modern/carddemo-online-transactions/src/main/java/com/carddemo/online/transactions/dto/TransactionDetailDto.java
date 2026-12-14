package com.carddemo.online.transactions.dto;

import java.math.BigDecimal;

/**
 * Full transaction detail DTO mirroring {@code COTRN01C} ({@code COTRN1A}) fields.
 */
public record TransactionDetailDto(
        String tranId,
        String cardNum,
        String tranTypeCd,
        Integer tranCatCd,
        String tranSource,
        BigDecimal tranAmt,
        String formattedAmt,
        String tranDesc,
        String tranOrigTs,
        String tranProcTs,
        Long merchantId,
        String merchantName,
        String merchantCity,
        String merchantZip) {
}
