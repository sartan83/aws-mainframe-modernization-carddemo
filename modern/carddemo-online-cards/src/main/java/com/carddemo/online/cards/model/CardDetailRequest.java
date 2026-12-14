package com.carddemo.online.cards.model;

/**
 * Request DTO for Credit Card Detail ({@code COCRDSLC}).
 */
public record CardDetailRequest(
        String acctId,
        String cardNum,
        String action) {

    public String normalizedAction() {
        if (action == null || action.isBlank()) {
            return CardScreenConstants.AID_ENTER;
        }
        return action.trim().toUpperCase();
    }
}
