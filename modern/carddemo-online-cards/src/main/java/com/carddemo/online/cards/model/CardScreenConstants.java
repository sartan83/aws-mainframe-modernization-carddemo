package com.carddemo.online.cards.model;

/**
 * Program, transaction, map, and exact message constants ported from
 * {@code COCRDLIC.cbl}, {@code COCRDSLC.cbl}, and {@code COCRDUPC.cbl}.
 */
public final class CardScreenConstants {

    private CardScreenConstants() {
    }

    // Programs, transactions, and BMS mapsets/maps
    public static final String PGM_CARD_LIST = "COCRDLIC";
    public static final String TRAN_CARD_LIST = "CCLI";
    public static final String MAPSET_CARD_LIST = "COCRDLI";
    public static final String MAP_CARD_LIST = "CCRDLIA";

    public static final String PGM_CARD_VIEW = "COCRDSLC";
    public static final String TRAN_CARD_VIEW = "CCDL";
    public static final String MAPSET_CARD_VIEW = "COCRDSL";
    public static final String MAP_CARD_VIEW = "CCRDSLA";

    public static final String PGM_CARD_UPDATE = "COCRDUPC";
    public static final String TRAN_CARD_UPDATE = "CCUP";
    public static final String MAPSET_CARD_UPDATE = "COCRDUP";
    public static final String MAP_CARD_UPDATE = "CCRDUPA";

    public static final String SCREEN_CARD_LIST = "/ui/cocrdli";
    public static final String SCREEN_CARD_VIEW = "/ui/cocrdsl";
    public static final String SCREEN_CARD_UPDATE = "/ui/cocrdup";
    public static final String SCREEN_MAIN_MENU = "/ui/comen01";

    public static final int LIST_PAGE_SIZE = 7;

    // AID / PF key actions
    public static final String AID_ENTER = "ENTER";
    public static final String AID_PF3 = "PF3";
    public static final String AID_PF5 = "PF5";
    public static final String AID_PF7 = "PF7";
    public static final String AID_PF8 = "PF8";
    public static final String AID_PF12 = "PF12";

    // Line selection codes (COCRDLIC)
    public static final String SELECT_VIEW = "S";
    public static final String SELECT_UPDATE = "U";

    // Exact COBOL messages — COCRDLIC
    public static final String MSG_LIST_INFORM_ACTIONS = "TYPE S FOR DETAIL, U TO UPDATE ANY RECORD";
    public static final String MSG_LIST_EXIT = "PF03 PRESSED.EXITING";
    public static final String MSG_LIST_NO_RECORDS_FOUND = "NO RECORDS FOUND FOR THIS SEARCH CONDITION.";
    public static final String MSG_LIST_MORE_THAN_ONE_ACTION = "PLEASE SELECT ONLY ONE RECORD TO VIEW OR UPDATE";
    public static final String MSG_LIST_INVALID_ACTION_CODE = "INVALID ACTION CODE";
    public static final String MSG_LIST_NO_PREV_PAGES = "NO PREVIOUS PAGES TO DISPLAY";
    public static final String MSG_LIST_NO_MORE_PAGES = "NO MORE PAGES TO DISPLAY";
    public static final String MSG_LIST_NO_MORE_RECORDS = "NO MORE RECORDS TO SHOW";

    // Exact COBOL messages — shared account/card filter validation
    public static final String MSG_ACCT_FILTER_INVALID = "ACCOUNT FILTER,IF SUPPLIED MUST BE A 11 DIGIT NUMBER";
    public static final String MSG_CARD_FILTER_INVALID = "CARD ID FILTER,IF SUPPLIED MUST BE A 16 DIGIT NUMBER";

    // Exact COBOL messages — COCRDSLC & COCRDUPC
    public static final String MSG_DETAIL_DISPLAYING = "Displaying requested details";
    public static final String MSG_PROMPT_FOR_INPUT = "Please enter Account and Card Number";
    public static final String MSG_EXIT = "PF03 pressed.Exiting";
    public static final String MSG_ACCT_NOT_PROVIDED = "Account number not provided";
    public static final String MSG_CARD_NOT_PROVIDED = "Card number not provided";
    public static final String MSG_NO_INPUT_RECEIVED = "No input received";
    public static final String MSG_DID_NOT_FIND_ACCTCARD = "Did not find cards for this search condition";
    public static final String MSG_DID_NOT_FIND_ACCT = "Did not find this account in cards database";

    // Exact COBOL messages — COCRDUPC
    public static final String MSG_UPDATE_DETAILS_SHOWN = "Details of selected card shown above";
    public static final String MSG_UPDATE_PROMPT_CHANGES = "Update card details presented above.";
    public static final String MSG_UPDATE_PROMPT_CONFIRM = "Changes validated.Press F5 to save";
    public static final String MSG_UPDATE_SUCCESS = "Changes committed to database";
    public static final String MSG_UPDATE_FAILURE = "Changes unsuccessful. Please try again";
    public static final String MSG_NAME_NOT_PROVIDED = "Card name not provided";
    public static final String MSG_NAME_MUST_BE_ALPHA = "Card name can only contain alphabets and spaces";
    public static final String MSG_NO_CHANGES_DETECTED = "No change detected with respect to values fetched.";
    public static final String MSG_STATUS_MUST_BE_YES_NO = "Card Active Status must be Y or N";
    public static final String MSG_EXPIRY_MONTH_INVALID = "Card expiry month must be between 1 and 12";
    public static final String MSG_EXPIRY_YEAR_INVALID = "Invalid card expiry year";
    public static final String MSG_COULD_NOT_LOCK = "Could not lock record for update";
    public static final String MSG_DATA_CHANGED_BEFORE_UPDATE = "Record changed by some one else. Please review";
    public static final String MSG_UPDATE_FAILED = "Update of record failed";

    // COMMAREA screenData keys
    public static final String KEY_LIST_PAGE_NUMBER = "COCRDLIC.pageNumber";
    public static final String KEY_LIST_LAST_PAGE_SHOWN = "COCRDLIC.lastPageShown";
    public static final String KEY_LIST_NEXT_PAGE_EXISTS = "COCRDLIC.nextPageExists";
    public static final String KEY_LIST_FIRST_CARD_NUM = "COCRDLIC.firstCardNum";
    public static final String KEY_LIST_LAST_CARD_NUM = "COCRDLIC.lastCardNum";
    public static final String KEY_LIST_ACCT_FILTER = "COCRDLIC.acctFilter";
    public static final String KEY_LIST_CARD_FILTER = "COCRDLIC.cardFilter";

    public static final String KEY_UPDATE_STATE = "COCRDUPC.changeAction";
    public static final String KEY_UPDATE_OLD_DETAILS = "COCRDUPC.oldDetails";
    public static final String KEY_UPDATE_NEW_DETAILS = "COCRDUPC.newDetails";
}
