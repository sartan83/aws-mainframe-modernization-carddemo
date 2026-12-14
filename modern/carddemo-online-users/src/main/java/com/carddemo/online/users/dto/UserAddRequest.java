package com.carddemo.online.users.dto;

/**
 * Request payload for adding a new user ({@code COUSR01C}).
 */
public record UserAddRequest(
        String userId,
        String firstName,
        String lastName,
        String password,
        String userType) {
}
