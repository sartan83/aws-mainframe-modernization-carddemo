package com.carddemo.online.users;

/**
 * Exact CICS program/transaction identifiers, COMMAREA screenData keys, and
 * COBOL status/error messages for User Security Administration
 * ({@code COUSR00C}–{@code COUSR03C}).
 */
public final class UserAdminMessages {

    private UserAdminMessages() {
    }

    public static final int PAGE_SIZE = 10;

    // Program names
    public static final String PGM_USER_LIST = "COUSR00C";
    public static final String PGM_USER_ADD = "COUSR01C";
    public static final String PGM_USER_UPDATE = "COUSR02C";
    public static final String PGM_USER_DELETE = "COUSR03C";

    // COMMAREA screenData keys (CDEMO-CU00/CU02/CU03-INFO)
    public static final String KEY_USRID_FIRST = "cu00.usrIdFirst";
    public static final String KEY_USRID_LAST = "cu00.usrIdLast";
    public static final String KEY_PAGE_NUM = "cu00.pageNum";
    public static final String KEY_NEXT_PAGE = "cu00.nextPage";
    public static final String KEY_USR_SEL_FLG = "cu00.usrSelFlg";
    public static final String KEY_USR_SELECTED = "cu00.usrSelected";

    // Access control messages
    public static final String MSG_UNAUTHENTICATED = "Please sign on to access this screen...";
    public static final String MSG_ADMIN_REQUIRED = "Access denied. Admin privileges required...";

    // COUSR00C messages
    public static final String MSG_INVALID_SELECTION = "Invalid selection. Valid values are U and D";
    public static final String MSG_ALREADY_AT_TOP = "You are already at the top of the page...";
    public static final String MSG_ALREADY_AT_BOTTOM = "You are already at the bottom of the page...";
    public static final String MSG_AT_TOP = "You are at the top of the page...";
    public static final String MSG_REACHED_TOP = "You have reached the top of the page...";
    public static final String MSG_REACHED_BOTTOM = "You have reached the bottom of the page...";
    public static final String MSG_UNABLE_TO_LOOKUP = "Unable to lookup User...";

    // COUSR01C / COUSR02C / COUSR03C validation messages
    public static final String MSG_FIRST_NAME_EMPTY = "First Name can NOT be empty...";
    public static final String MSG_LAST_NAME_EMPTY = "Last Name can NOT be empty...";
    public static final String MSG_USER_ID_EMPTY = "User ID can NOT be empty...";
    public static final String MSG_PASSWORD_EMPTY = "Password can NOT be empty...";
    public static final String MSG_USER_TYPE_EMPTY = "User Type can NOT be empty...";
    public static final String MSG_USER_TYPE_INVALID = "User Type must be A (Admin) or U (User)...";
    public static final String MSG_USER_ID_TOO_LONG = "User ID must be at most 8 characters...";
    public static final String MSG_FIRST_NAME_TOO_LONG = "First Name must be at most 20 characters...";
    public static final String MSG_LAST_NAME_TOO_LONG = "Last Name must be at most 20 characters...";
    public static final String MSG_PASSWORD_TOO_LONG = "Password must be at most 8 characters...";

    // COUSR01C persistence messages
    public static final String MSG_USER_ALREADY_EXISTS = "User ID already exist...";
    public static final String MSG_UNABLE_TO_ADD = "Unable to Add User...";

    // COUSR02C messages
    public static final String MSG_PRESS_PF5_TO_SAVE = "Press PF5 key to save your updates ...";
    public static final String MSG_USER_NOT_FOUND = "User ID NOT found...";
    public static final String MSG_PLEASE_MODIFY = "Please modify to update ...";
    public static final String MSG_UNABLE_TO_UPDATE = "Unable to Update User...";

    // COUSR03C messages
    public static final String MSG_PRESS_PF5_TO_DELETE = "Press PF5 key to delete this user ...";

    public static String userAdded(String userId) {
        return "User " + userId + " has been added ...";
    }

    public static String userUpdated(String userId) {
        return "User " + userId + " has been updated ...";
    }

    public static String userDeleted(String userId) {
        return "User " + userId + " has been deleted ...";
    }
}
