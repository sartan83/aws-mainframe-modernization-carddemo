package com.carddemo.online.cards.model;

/**
 * Request DTO for Credit Card Update ({@code COCRDUPC}).
 * Includes optional {@code expectedOriginal} snapshot for stateless REST optimistic concurrency checks.
 */
public record CardUpdateRequest(
        String acctId,
        String cardNum,
        String embossedName,
        String activeStatus,
        String expiryMonth,
        String expiryYear,
        String expiryDay,
        String action,
        CardDetailDto expectedOriginal) {

    public String normalizedAction() {
        if (action == null || action.isBlank()) {
            return CardScreenConstants.AID_ENTER;
        }
        return action.trim().toUpperCase();
    }
}
