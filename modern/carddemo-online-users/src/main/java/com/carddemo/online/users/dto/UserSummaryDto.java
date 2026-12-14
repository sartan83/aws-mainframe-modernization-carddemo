package com.carddemo.online.users.dto;

import com.carddemo.data.entity.UserSecurityEntity;

/**
 * Non-sensitive user projection for {@code COUSR00C} list rows and
 * {@code COUSR03C} delete confirmation (excludes password).
 */
public record UserSummaryDto(
        String userId,
        String firstName,
        String lastName,
        String userType) {

    public static UserSummaryDto fromEntity(UserSecurityEntity entity) {
        return new UserSummaryDto(
                entity.getUserId(),
                entity.getFirstName(),
                entity.getLastName(),
                entity.getUserType());
    }
}
