package com.carddemo.online.users.dto;

import com.carddemo.data.entity.UserSecurityEntity;

/**
 * Full user record projection for {@code COUSR01C} add and {@code COUSR02C} update screens.
 */
public record UserDetailDto(
        String userId,
        String firstName,
        String lastName,
        String password,
        String userType) {

    public static UserDetailDto fromEntity(UserSecurityEntity entity) {
        return new UserDetailDto(
                entity.getUserId(),
                entity.getFirstName(),
                entity.getLastName(),
                entity.getPassword(),
                entity.getUserType());
    }

    public static UserDetailDto empty() {
        return new UserDetailDto("", "", "", "", "");
    }
}
