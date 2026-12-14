package com.carddemo.online.cards.model;

import java.util.Collections;
import java.util.List;

/**
 * Request DTO for Credit Card List ({@code COCRDLIC}) operations:
 * filter, page forward/backward (PF8/PF7), select row (S/U), or exit (PF3).
 */
public record CardListRequest(
        String acctId,
        String cardNum,
        Integer pageNumber,
        String action,
        List<String> rowSelections,
        List<String> displayedCardNums,
        List<String> displayedAcctIds) {

    public CardListRequest {
        rowSelections = rowSelections == null ? List.of() : Collections.unmodifiableList(rowSelections);
        displayedCardNums = displayedCardNums == null ? List.of() : Collections.unmodifiableList(displayedCardNums);
        displayedAcctIds = displayedAcctIds == null ? List.of() : Collections.unmodifiableList(displayedAcctIds);
    }

    public static CardListRequest initial() {
        return new CardListRequest(null, null, 1, CardScreenConstants.AID_ENTER, List.of(), List.of(), List.of());
    }

    public static CardListRequest filter(String acctId, String cardNum, int pageNumber) {
        return new CardListRequest(acctId, cardNum, pageNumber, CardScreenConstants.AID_ENTER, List.of(), List.of(), List.of());
    }

    public String normalizedAction() {
        if (action == null || action.isBlank()) {
            return CardScreenConstants.AID_ENTER;
        }
        return action.trim().toUpperCase();
    }
}
