package com.carddemo.online.auth.dto;

/**
 * Request payload for {@code COSGN00C} sign-on ({@code POST /api/auth/signon}).
 */
public record SignonRequest(
        String userId,
        String password,
        String action) {

    public SignonRequest(String userId, String password) {
        this(userId, password, null);
    }
}
