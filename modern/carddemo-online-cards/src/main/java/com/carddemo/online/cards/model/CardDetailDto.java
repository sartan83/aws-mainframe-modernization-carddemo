package com.carddemo.online.cards.model;

import com.carddemo.data.entity.CardEntity;

import java.io.Serial;
import java.io.Serializable;
import java.util.Locale;

/**
 * Card detail DTO mirroring {@code CVACT02Y} and the {@code CCRDSLA}/{@code CCRDUPA}
 * screen fields as well as {@code CCUP-OLD-DETAILS}/{@code CCUP-NEW-DETAILS}.
 */
public record CardDetailDto(
        String acctId,
        String cardNum,
        Integer cvvCd,
        String embossedName,
        String expiryMonth,
        String expiryYear,
        String expiryDay,
        String expirationDate,
        String activeStatus) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static CardDetailDto fromEntity(CardEntity entity) {
        String formattedAcctId = formatAcctId(entity.getAcctId());
        String expDate = entity.getExpirationDate() == null ? "" : entity.getExpirationDate().trim();
        String year = extractPart(expDate, 0, 4);
        String month = extractPart(expDate, 5, 7);
        String day = extractPart(expDate, 8, 10);
        String name = entity.getEmbossedName() == null ? "" : entity.getEmbossedName().trim();
        String status = entity.getActiveStatus() == null ? "" : entity.getActiveStatus().trim();
        return new CardDetailDto(
                formattedAcctId,
                entity.getCardNum() == null ? "" : entity.getCardNum().trim(),
                entity.getCvvCd(),
                name,
                month,
                year,
                day,
                expDate,
                status
        );
    }

    /**
     * Produces a snapshot with uppercased embossed name matching COBOL
     * {@code 9000-READ-DATA} / {@code 9300-CHECK-CHANGE-IN-REC}.
     */
    public CardDetailDto normalizedForComparison() {
        String normName = embossedName == null ? "" : embossedName.trim().toUpperCase(Locale.ROOT);
        String normStatus = activeStatus == null ? "" : activeStatus.trim().toUpperCase(Locale.ROOT);
        String normMonth = normalizeTwoDigits(expiryMonth);
        String normYear = expiryYear == null ? "" : expiryYear.trim();
        String normDay = normalizeTwoDigits(expiryDay);
        String normExpDate = (!normYear.isEmpty() && !normMonth.isEmpty() && !normDay.isEmpty())
                ? normYear + "-" + normMonth + "-" + normDay
                : (expirationDate == null ? "" : expirationDate.trim());
        return new CardDetailDto(
                acctId == null ? "" : acctId.trim(),
                cardNum == null ? "" : cardNum.trim(),
                cvvCd,
                normName,
                normMonth,
                normYear,
                normDay,
                normExpDate,
                normStatus
        );
    }

    public static String formatAcctId(Long acctId) {
        if (acctId == null) {
            return "";
        }
        return String.format("%011d", acctId);
    }

    private static String extractPart(String expDate, int start, int end) {
        if (expDate == null || expDate.length() < end) {
            return "";
        }
        return expDate.substring(start, end);
    }

    private static String normalizeTwoDigits(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() == 1 && Character.isDigit(trimmed.charAt(0))) {
            return "0" + trimmed;
        }
        return trimmed;
    }
}
