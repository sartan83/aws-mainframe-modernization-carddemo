package com.carddemo.online.accounts.dto;

/**
 * State machine action values ported from {@code COACTUPC.cbl} {@code ACUP-CHANGE-ACTION}.
 */
public enum AccountUpdateAction {
    DETAILS_NOT_FETCHED,
    SHOW_DETAILS,
    CHANGES_NOT_OK,
    CHANGES_OK_NOT_CONFIRMED,
    CHANGES_OKAYED_AND_DONE,
    CHANGES_FAILED
}
