package com.carddemo.common;

import java.util.Objects;

/**
 * Field-level validation error returned inside {@link ScreenResponse} for both
 * REST API callers and Thymeleaf form highlighting.
 */
public record ScreenFieldError(String field, String message, String code) {

    public ScreenFieldError {
        Objects.requireNonNull(field, "field must not be null");
        Objects.requireNonNull(message, "message must not be null");
    }

    public ScreenFieldError(String field, String message) {
        this(field, message, null);
    }
}
