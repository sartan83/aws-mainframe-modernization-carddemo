package com.carddemo.online.users.dto;

/**
 * Request payload for updating an existing user ({@code COUSR02C}).
 */
public record UserUpdateRequest(
        String userId,
        String firstName,
        String lastName,
        String password,
        String userType) {
}
