package com.carddemo.common;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Standard response contract shared by all Phase 2 online REST and Thymeleaf
 * controllers. Mirrors a CICS BMS screen send + COMMAREA handoff.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ScreenResponse {

    private final String nextScreen;
    private final String message;
    private final MessageSeverity messageSeverity;
    private final CardDemoCommarea commarea;
    private final Map<String, Object> fields;
    private final List<ScreenFieldError> fieldErrors;

    private ScreenResponse(Builder builder) {
        this.nextScreen = builder.nextScreen;
        this.message = builder.message;
        this.messageSeverity = builder.messageSeverity;
        this.commarea = builder.commarea;
        this.fields = Collections.unmodifiableMap(new LinkedHashMap<>(builder.fields));
        this.fieldErrors = Collections.unmodifiableList(new ArrayList<>(builder.fieldErrors));
    }

    public static Builder builder(String nextScreen) {
        return new Builder(nextScreen);
    }

    public static ScreenResponse ok(String nextScreen, CardDemoCommarea commarea) {
        return builder(nextScreen)
                .commarea(commarea)
                .messageSeverity(MessageSeverity.INFO)
                .build();
    }

    public static ScreenResponse info(String nextScreen, String message, CardDemoCommarea commarea) {
        return builder(nextScreen)
                .message(message)
                .messageSeverity(MessageSeverity.INFO)
                .commarea(commarea)
                .build();
    }

    public static ScreenResponse success(String nextScreen, String message, CardDemoCommarea commarea) {
        return builder(nextScreen)
                .message(message)
                .messageSeverity(MessageSeverity.SUCCESS)
                .commarea(commarea)
                .build();
    }

    public static ScreenResponse error(String nextScreen, String message, CardDemoCommarea commarea) {
        return builder(nextScreen)
                .message(message)
                .messageSeverity(MessageSeverity.ERROR)
                .commarea(commarea)
                .build();
    }

    public String getNextScreen() {
        return nextScreen;
    }

    public String getMessage() {
        return message;
    }

    public MessageSeverity getMessageSeverity() {
        return messageSeverity;
    }

    public CardDemoCommarea getCommarea() {
        return commarea;
    }

    public Map<String, Object> getFields() {
        return fields;
    }

    public List<ScreenFieldError> getFieldErrors() {
        return fieldErrors;
    }

    public boolean hasErrors() {
        return messageSeverity == MessageSeverity.ERROR || !fieldErrors.isEmpty();
    }

    public static final class Builder {

        private final String nextScreen;
        private String message = "";
        private MessageSeverity messageSeverity = MessageSeverity.INFO;
        private CardDemoCommarea commarea;
        private final Map<String, Object> fields = new LinkedHashMap<>();
        private final List<ScreenFieldError> fieldErrors = new ArrayList<>();

        private Builder(String nextScreen) {
            this.nextScreen = Objects.requireNonNull(nextScreen, "nextScreen must not be null");
        }

        public Builder message(String message) {
            this.message = message == null ? "" : message;
            return this;
        }

        public Builder messageSeverity(MessageSeverity messageSeverity) {
            this.messageSeverity = Objects.requireNonNull(messageSeverity, "messageSeverity must not be null");
            return this;
        }

        public Builder commarea(CardDemoCommarea commarea) {
            this.commarea = commarea;
            return this;
        }

        public Builder field(String name, Object value) {
            Objects.requireNonNull(name, "field name must not be null");
            this.fields.put(name, value);
            return this;
        }

        public Builder fields(Map<String, ?> values) {
            if (values != null) {
                this.fields.putAll(values);
            }
            return this;
        }

        public Builder fieldError(String field, String message) {
            this.fieldErrors.add(new ScreenFieldError(field, message));
            return this;
        }

        public Builder fieldError(String field, String message, String code) {
            this.fieldErrors.add(new ScreenFieldError(field, message, code));
            return this;
        }

        public Builder fieldError(ScreenFieldError error) {
            this.fieldErrors.add(Objects.requireNonNull(error, "error must not be null"));
            return this;
        }

        public Builder fieldErrors(List<ScreenFieldError> errors) {
            if (errors != null) {
                this.fieldErrors.addAll(errors);
            }
            return this;
        }

        public ScreenResponse build() {
            return new ScreenResponse(this);
        }
    }
}
