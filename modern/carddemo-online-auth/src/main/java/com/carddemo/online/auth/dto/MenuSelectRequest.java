package com.carddemo.online.auth.dto;

/**
 * Request payload for {@code COMEN01C} and {@code COADM01C} option selection
 * ({@code POST /api/menu/main}, {@code POST /api/menu/admin}).
 */
public record MenuSelectRequest(
        String option,
        String action) {

    public MenuSelectRequest(String option) {
        this(option, null);
    }
}
