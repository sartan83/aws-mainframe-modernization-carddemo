package com.carddemo.online.cards.model;

/**
 * State machine values mirroring {@code CCUP-CHANGE-ACTION} in {@code COCRDUPC.cbl}.
 */
public enum CardUpdateState {
    DETAILS_NOT_FETCHED(" "),
    SHOW_DETAILS("S"),
    CHANGES_NOT_OK("E"),
    CHANGES_OK_NOT_CONFIRMED("N"),
    CHANGES_OKAYED_AND_DONE("C"),
    CHANGES_OKAYED_LOCK_ERROR("L"),
    CHANGES_OKAYED_BUT_FAILED("F");

    private final String cobolCode;

    CardUpdateState(String cobolCode) {
        this.cobolCode = cobolCode;
    }

    public String cobolCode() {
        return cobolCode;
    }

    public boolean isChangesMade() {
        return this == CHANGES_NOT_OK
                || this == CHANGES_OK_NOT_CONFIRMED
                || this == CHANGES_OKAYED_AND_DONE
                || this == CHANGES_OKAYED_LOCK_ERROR
                || this == CHANGES_OKAYED_BUT_FAILED;
    }

    public boolean isFailed() {
        return this == CHANGES_OKAYED_LOCK_ERROR || this == CHANGES_OKAYED_BUT_FAILED;
    }
}
