package com.carddemo.batch.posting.model;

/**
 * Exact COBOL validation fail reason codes and descriptions from {@code CBTRN02C.cbl}.
 */
public enum RejectReason {

    INVALID_CARD_NUMBER(100, "INVALID CARD NUMBER FOUND"),
    ACCOUNT_NOT_FOUND(101, "ACCOUNT RECORD NOT FOUND"),
    OVERLIMIT_TRANSACTION(102, "OVERLIMIT TRANSACTION"),
    AFTER_ACCOUNT_EXPIRATION(103, "TRANSACTION RECEIVED AFTER ACCT EXPIRATION"),
    ACCOUNT_REWRITE_NOT_FOUND(109, "ACCOUNT RECORD NOT FOUND");

    private final int code;
    private final String description;

    RejectReason(int code, String description) {
        this.code = code;
        this.description = description;
    }

    public int code() {
        return code;
    }

    public String description() {
        return description;
    }
}
