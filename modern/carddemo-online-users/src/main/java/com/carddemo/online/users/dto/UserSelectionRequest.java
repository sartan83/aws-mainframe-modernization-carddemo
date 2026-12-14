package com.carddemo.online.users.dto;

/**
 * Request payload for line selection on {@code COUSR00C} ({@code U} or {@code D}).
 */
public record UserSelectionRequest(
        String selectionCode,
        String selectedUserId) {
}
