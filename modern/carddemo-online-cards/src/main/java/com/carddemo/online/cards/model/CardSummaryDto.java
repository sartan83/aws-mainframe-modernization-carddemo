package com.carddemo.online.cards.model;

import java.io.Serial;
import java.io.Serializable;

/**
 * Single row displayed in the 7-row Credit Card List ({@code COCRDLIC} / {@code CCRDLIA}).
 */
public record CardSummaryDto(
        int rowIndex,
        String acctId,
        String cardNum,
        String activeStatus,
        String selection,
        boolean selectionError) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static CardSummaryDto of(int rowIndex, String acctId, String cardNum, String activeStatus) {
        return new CardSummaryDto(rowIndex, acctId, cardNum, activeStatus, "", false);
    }

    public CardSummaryDto withSelection(String selection, boolean selectionError) {
        return new CardSummaryDto(rowIndex, acctId, cardNum, activeStatus, selection == null ? "" : selection, selectionError);
    }
}
