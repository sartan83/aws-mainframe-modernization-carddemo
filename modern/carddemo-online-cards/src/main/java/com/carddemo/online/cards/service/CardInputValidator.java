package com.carddemo.online.cards.service;

import com.carddemo.online.cards.model.CardScreenConstants;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure COBOL-faithful validation routines ported from
 * {@code COCRDLIC.cbl}, {@code COCRDSLC.cbl}, and {@code COCRDUPC.cbl}.
 */
public final class CardInputValidator {

    private static final int ACCT_ID_LENGTH = 11;
    private static final int CARD_NUM_LENGTH = 16;
    private static final int MAX_EMBOSSED_NAME_LENGTH = 50;
    private static final int MIN_EXPIRY_YEAR = 1950;
    private static final int MAX_EXPIRY_YEAR = 2099;

    private CardInputValidator() {
    }

    public enum FilterStatus {
        BLANK,
        VALID,
        INVALID
    }

    public record AccountValidationResult(FilterStatus status, Long acctId, String normalizedAcctId, String errorMessage) {
        public boolean isValid() {
            return status == FilterStatus.VALID;
        }

        public boolean isBlank() {
            return status == FilterStatus.BLANK;
        }

        public boolean isInvalid() {
            return status == FilterStatus.INVALID;
        }
    }

    public record CardNumValidationResult(FilterStatus status, String normalizedCardNum, String errorMessage) {
        public boolean isValid() {
            return status == FilterStatus.VALID;
        }

        public boolean isBlank() {
            return status == FilterStatus.BLANK;
        }

        public boolean isInvalid() {
            return status == FilterStatus.INVALID;
        }
    }

    public record FieldValidationResult(boolean valid, boolean blank, String normalizedValue, String errorMessage) {
    }

    public record LineActionValidationResult(
            boolean valid,
            int selectedIndex,
            String selectedAction,
            List<Integer> errorRowIndices,
            String errorMessage) {

        public boolean hasSelection() {
            return valid && selectedIndex >= 0;
        }
    }

    /**
     * Port of {@code 2210-EDIT-ACCOUNT} / {@code 1210-EDIT-ACCOUNT}.
     * Replaces {@code "*"} or spaces with blank; rejects zero, non-numeric, or length != 11.
     */
    public static AccountValidationResult validateAccountId(String rawAcctId, boolean required) {
        String cleaned = cleanAsteriskOrSpaces(rawAcctId);
        if (cleaned.isEmpty() || isAllZeros(cleaned)) {
            if (required) {
                return new AccountValidationResult(
                        FilterStatus.BLANK, null, "", CardScreenConstants.MSG_ACCT_NOT_PROVIDED);
            }
            return new AccountValidationResult(FilterStatus.BLANK, null, "", null);
        }

        if (cleaned.length() != ACCT_ID_LENGTH || !isAllDigits(cleaned)) {
            return new AccountValidationResult(
                    FilterStatus.INVALID, null, cleaned, CardScreenConstants.MSG_ACCT_FILTER_INVALID);
        }

        long parsed = Long.parseLong(cleaned);
        if (parsed == 0L) {
            if (required) {
                return new AccountValidationResult(
                        FilterStatus.BLANK, null, "", CardScreenConstants.MSG_ACCT_NOT_PROVIDED);
            }
            return new AccountValidationResult(FilterStatus.BLANK, null, "", null);
        }
        return new AccountValidationResult(FilterStatus.VALID, parsed, cleaned, null);
    }

    /**
     * Port of {@code 2220-EDIT-CARD} / {@code 1220-EDIT-CARD}.
     * Replaces {@code "*"} or spaces with blank; rejects zero, non-numeric, or length != 16.
     */
    public static CardNumValidationResult validateCardNumber(String rawCardNum, boolean required) {
        String cleaned = cleanAsteriskOrSpaces(rawCardNum);
        if (cleaned.isEmpty() || isAllZeros(cleaned)) {
            if (required) {
                return new CardNumValidationResult(
                        FilterStatus.BLANK, "", CardScreenConstants.MSG_CARD_NOT_PROVIDED);
            }
            return new CardNumValidationResult(FilterStatus.BLANK, "", null);
        }

        if (cleaned.length() != CARD_NUM_LENGTH || !isAllDigits(cleaned)) {
            return new CardNumValidationResult(
                    FilterStatus.INVALID, cleaned, CardScreenConstants.MSG_CARD_FILTER_INVALID);
        }

        return new CardNumValidationResult(FilterStatus.VALID, cleaned, null);
    }

    /**
     * Port of {@code 2250-EDIT-ARRAY} in {@code COCRDLIC.cbl}.
     * Allows at most one row selected with {@code S} (view) or {@code U} (update).
     */
    public static LineActionValidationResult validateLineActions(List<String> rowSelections, int rowCount) {
        int limit = Math.min(Math.min(rowSelections.size(), rowCount), CardScreenConstants.LIST_PAGE_SIZE);
        int validActionCount = 0;
        for (int i = 0; i < limit; i++) {
            String sel = normalizeSelection(rowSelections.get(i));
            if (CardScreenConstants.SELECT_VIEW.equals(sel) || CardScreenConstants.SELECT_UPDATE.equals(sel)) {
                validActionCount++;
            }
        }

        boolean moreThanOne = validActionCount > 1;
        String errorMessage = moreThanOne ? CardScreenConstants.MSG_LIST_MORE_THAN_ONE_ACTION : null;
        List<Integer> errorRows = new ArrayList<>();
        int selectedIndex = -1;
        String selectedAction = null;

        for (int i = 0; i < limit; i++) {
            String sel = normalizeSelection(rowSelections.get(i));
            if (CardScreenConstants.SELECT_VIEW.equals(sel) || CardScreenConstants.SELECT_UPDATE.equals(sel)) {
                selectedIndex = i;
                selectedAction = sel;
                if (moreThanOne) {
                    errorRows.add(i);
                }
            } else if (!sel.isEmpty()) {
                errorRows.add(i);
                if (errorMessage == null) {
                    errorMessage = CardScreenConstants.MSG_LIST_INVALID_ACTION_CODE;
                }
            }
        }

        if (errorMessage != null) {
            return new LineActionValidationResult(false, -1, null, List.copyOf(errorRows), errorMessage);
        }
        return new LineActionValidationResult(true, selectedIndex, selectedAction, List.of(), null);
    }

    /**
     * Port of {@code 1230-EDIT-NAME} in {@code COCRDUPC.cbl}.
     * Required, max 50 chars, ASCII letters and spaces only.
     */
    public static FieldValidationResult validateEmbossedName(String rawName) {
        String cleaned = cleanAsteriskOrSpaces(rawName);
        if (cleaned.isEmpty() || isAllZeros(cleaned)) {
            return new FieldValidationResult(false, true, "", CardScreenConstants.MSG_NAME_NOT_PROVIDED);
        }
        if (cleaned.length() > MAX_EMBOSSED_NAME_LENGTH) {
            return new FieldValidationResult(false, false, cleaned, CardScreenConstants.MSG_NAME_MUST_BE_ALPHA);
        }
        for (int i = 0; i < cleaned.length(); i++) {
            char c = cleaned.charAt(i);
            boolean isAlpha = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || c == ' ';
            if (!isAlpha) {
                return new FieldValidationResult(false, false, cleaned, CardScreenConstants.MSG_NAME_MUST_BE_ALPHA);
            }
        }
        return new FieldValidationResult(true, false, cleaned, null);
    }

    /**
     * Port of {@code 1240-EDIT-CARDSTATUS} in {@code COCRDUPC.cbl}.
     * Must be exact {@code 'Y'} or {@code 'N'}.
     */
    public static FieldValidationResult validateActiveStatus(String rawStatus) {
        String cleaned = cleanAsteriskOrSpaces(rawStatus);
        if (cleaned.isEmpty() || isAllZeros(cleaned)) {
            return new FieldValidationResult(false, true, "", CardScreenConstants.MSG_STATUS_MUST_BE_YES_NO);
        }
        if ("Y".equals(cleaned) || "N".equals(cleaned)) {
            return new FieldValidationResult(true, false, cleaned, null);
        }
        return new FieldValidationResult(false, false, cleaned, CardScreenConstants.MSG_STATUS_MUST_BE_YES_NO);
    }

    /**
     * Port of {@code 1250-EDIT-EXPIRY-MON} in {@code COCRDUPC.cbl}.
     * Must be numeric in range {@code 1..12}, normalized to 2-digit zero-padded string.
     */
    public static FieldValidationResult validateExpiryMonth(String rawMonth) {
        String cleaned = cleanAsteriskOrSpaces(rawMonth);
        if (cleaned.isEmpty() || isAllZeros(cleaned)) {
            return new FieldValidationResult(false, true, "", CardScreenConstants.MSG_EXPIRY_MONTH_INVALID);
        }
        if (cleaned.length() > 2 || !isAllDigits(cleaned)) {
            return new FieldValidationResult(false, false, cleaned, CardScreenConstants.MSG_EXPIRY_MONTH_INVALID);
        }
        int month = Integer.parseInt(cleaned);
        if (month < 1 || month > 12) {
            return new FieldValidationResult(false, false, cleaned, CardScreenConstants.MSG_EXPIRY_MONTH_INVALID);
        }
        return new FieldValidationResult(true, false, String.format("%02d", month), null);
    }

    /**
     * Port of {@code 1260-EDIT-EXPIRY-YEAR} in {@code COCRDUPC.cbl}.
     * Must be 4-digit numeric in range {@code 1950..2099}.
     */
    public static FieldValidationResult validateExpiryYear(String rawYear) {
        String cleaned = cleanAsteriskOrSpaces(rawYear);
        if (cleaned.isEmpty() || isAllZeros(cleaned)) {
            return new FieldValidationResult(false, true, "", CardScreenConstants.MSG_EXPIRY_YEAR_INVALID);
        }
        if (cleaned.length() != 4 || !isAllDigits(cleaned)) {
            return new FieldValidationResult(false, false, cleaned, CardScreenConstants.MSG_EXPIRY_YEAR_INVALID);
        }
        int year = Integer.parseInt(cleaned);
        if (year < MIN_EXPIRY_YEAR || year > MAX_EXPIRY_YEAR) {
            return new FieldValidationResult(false, false, cleaned, CardScreenConstants.MSG_EXPIRY_YEAR_INVALID);
        }
        return new FieldValidationResult(true, false, String.format("%04d", year), null);
    }

    public static String cleanAsteriskOrSpaces(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || "*".equals(trimmed)) {
            return "";
        }
        return trimmed;
    }

    private static String normalizeSelection(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim();
    }

    public static boolean isAllDigits(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    public static boolean isAllZeros(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) != '0') {
                return false;
            }
        }
        return true;
    }
}
