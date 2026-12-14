package com.carddemo.common;

import java.util.List;
import java.util.Optional;

/**
 * Shared CardDemo constants ported from {@code COTTL01Y.cpy}, {@code CSDAT01Y.cpy},
 * {@code COMEN02Y.cpy}, and {@code COADM02Y.cpy}.
 */
public final class CardDemoConstants {

    private CardDemoConstants() {
    }

    // COTTL01Y.cpy — CCDA-SCREEN-TITLE (exact 40-char fixed values + trimmed forms)
    public static final String TITLE_01 = "      AWS Mainframe Modernization       ";
    public static final String TITLE_02 = "              CardDemo                  ";
    public static final String THANK_YOU_TITLE = "Thank you for using CCDA application... ";

    public static final String TITLE_01_TRIMMED = TITLE_01.trim();
    public static final String TITLE_02_TRIMMED = TITLE_02.trim();
    public static final String THANK_YOU_TITLE_TRIMMED = THANK_YOU_TITLE.trim();

    // CSDAT01Y.cpy — WS-DATE-TIME display formats
    public static final String DATE_PATTERN_MM_DD_YY = "MM/dd/yy";
    public static final String TIME_PATTERN_HH_MM_SS = "HH:mm:ss";
    public static final String DATE_PATTERN_YYYY_MM_DD = "yyyy-MM-dd";
    public static final String DATE_PATTERN_YYYYMMDD = "yyyyMMdd";
    public static final String TIMESTAMP_PATTERN = "yyyy-MM-dd HH:mm:ss.SSSSSS";

    // Core CICS Transaction IDs and Program Names
    public static final String TRAN_SIGNON = "CC00";
    public static final String PGM_SIGNON = "COSGN00C";

    public static final String TRAN_MAIN_MENU = "CM00";
    public static final String PGM_MAIN_MENU = "COMEN01C";

    public static final String TRAN_ADMIN_MENU = "CA00";
    public static final String PGM_ADMIN_MENU = "COADM01C";

    public static final String TRAN_USER_LIST = "CU00";
    public static final String TRAN_USER_ADD = "CU01";
    public static final String TRAN_USER_UPDATE = "CU02";
    public static final String TRAN_USER_DELETE = "CU03";

    public static final String TRAN_ACCT_VIEW = "CAVW";
    public static final String TRAN_ACCT_UPDATE = "CAUP";

    public static final String TRAN_CARD_LIST = "CCLI";
    public static final String TRAN_CARD_VIEW = "CCDL";
    public static final String TRAN_CARD_UPDATE = "CCUP";

    public static final String TRAN_TRAN_LIST = "CT00";
    public static final String TRAN_TRAN_VIEW = "CT01";
    public static final String TRAN_TRAN_ADD = "CT02";
    public static final String TRAN_TRAN_REPORT = "CR00";

    public static final String TRAN_BILL_PAY = "CB00";
    public static final String TRAN_AUTH_LIST = "CP00";
    public static final String TRAN_AUTH_DETAIL = "CPVS";

    public static final String TRAN_TRANTYPE_LIST = "CTLI";
    public static final String TRAN_TRANTYPE_UPDATE = "CTTU";

    /**
     * Metadata entry for a CardDemo menu option ({@code COMEN02Y.cpy} / {@code COADM02Y.cpy}).
     */
    public record MenuOption(int number, String name, String programName, String userType) {
        public boolean isAdminOnly() {
            return CardDemoCommarea.USER_TYPE_ADMIN.equalsIgnoreCase(userType);
        }
    }

    // COMEN02Y.cpy — CARDDEMO-MAIN-MENU-OPTIONS (CDEMO-MENU-OPT-COUNT = 11)
    public static final int MAIN_MENU_OPTION_COUNT = 11;

    public static final List<MenuOption> MAIN_MENU_OPTIONS = List.of(
            new MenuOption(1, "Account View", "COACTVWC", CardDemoCommarea.USER_TYPE_USER),
            new MenuOption(2, "Account Update", "COACTUPC", CardDemoCommarea.USER_TYPE_USER),
            new MenuOption(3, "Credit Card List", "COCRDLIC", CardDemoCommarea.USER_TYPE_USER),
            new MenuOption(4, "Credit Card View", "COCRDSLC", CardDemoCommarea.USER_TYPE_USER),
            new MenuOption(5, "Credit Card Update", "COCRDUPC", CardDemoCommarea.USER_TYPE_USER),
            new MenuOption(6, "Transaction List", "COTRN00C", CardDemoCommarea.USER_TYPE_USER),
            new MenuOption(7, "Transaction View", "COTRN01C", CardDemoCommarea.USER_TYPE_USER),
            new MenuOption(8, "Transaction Add", "COTRN02C", CardDemoCommarea.USER_TYPE_USER),
            new MenuOption(9, "Transaction Reports", "CORPT00C", CardDemoCommarea.USER_TYPE_USER),
            new MenuOption(10, "Bill Payment", "COBIL00C", CardDemoCommarea.USER_TYPE_USER),
            new MenuOption(11, "Pending Authorization View", "COPAUS0C", CardDemoCommarea.USER_TYPE_USER)
    );

    // COADM02Y.cpy — CARDDEMO-ADMIN-MENU-OPTIONS (CDEMO-ADMIN-OPT-COUNT = 6)
    public static final int ADMIN_MENU_OPTION_COUNT = 6;

    public static final List<MenuOption> ADMIN_MENU_OPTIONS = List.of(
            new MenuOption(1, "User List (Security)", "COUSR00C", CardDemoCommarea.USER_TYPE_ADMIN),
            new MenuOption(2, "User Add (Security)", "COUSR01C", CardDemoCommarea.USER_TYPE_ADMIN),
            new MenuOption(3, "User Update (Security)", "COUSR02C", CardDemoCommarea.USER_TYPE_ADMIN),
            new MenuOption(4, "User Delete (Security)", "COUSR03C", CardDemoCommarea.USER_TYPE_ADMIN),
            new MenuOption(5, "Transaction Type List/Update (Db2)", "COTRTLIC", CardDemoCommarea.USER_TYPE_ADMIN),
            new MenuOption(6, "Transaction Type Maintenance (Db2)", "COTRTUPC", CardDemoCommarea.USER_TYPE_ADMIN)
    );

    public static Optional<MenuOption> findMainMenuOption(int optionNumber) {
        return MAIN_MENU_OPTIONS.stream()
                .filter(opt -> opt.number() == optionNumber)
                .findFirst();
    }

    public static Optional<MenuOption> findAdminMenuOption(int optionNumber) {
        return ADMIN_MENU_OPTIONS.stream()
                .filter(opt -> opt.number() == optionNumber)
                .findFirst();
    }
}
