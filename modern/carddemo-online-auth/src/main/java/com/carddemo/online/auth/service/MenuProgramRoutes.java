package com.carddemo.online.auth.service;

import com.carddemo.common.CardDemoConstants;

import java.util.Map;

/**
 * Maps COBOL CICS program names from {@code COMEN02Y.cpy} and {@code COADM02Y.cpy}
 * to their CICS transaction IDs and modernized Thymeleaf UI routes.
 */
public final class MenuProgramRoutes {

    public record Route(String programName, String tranId, String uiPath) {
    }

    private static final Map<String, Route> ROUTES = Map.ofEntries(
            // Auth & Menus
            entry(CardDemoConstants.PGM_SIGNON, CardDemoConstants.TRAN_SIGNON, "/ui/cosgn00"),
            entry(CardDemoConstants.PGM_MAIN_MENU, CardDemoConstants.TRAN_MAIN_MENU, "/ui/comen01"),
            entry(CardDemoConstants.PGM_ADMIN_MENU, CardDemoConstants.TRAN_ADMIN_MENU, "/ui/coadm01"),

            // Main Menu options (COMEN02Y.cpy)
            entry("COACTVWC", CardDemoConstants.TRAN_ACCT_VIEW, "/ui/coactvw"),
            entry("COACTUPC", CardDemoConstants.TRAN_ACCT_UPDATE, "/ui/coactup"),
            entry("COCRDLIC", CardDemoConstants.TRAN_CARD_LIST, "/ui/cocrdli"),
            entry("COCRDSLC", CardDemoConstants.TRAN_CARD_VIEW, "/ui/cocrdsl"),
            entry("COCRDUPC", CardDemoConstants.TRAN_CARD_UPDATE, "/ui/cocrdup"),
            entry("COTRN00C", CardDemoConstants.TRAN_TRAN_LIST, "/ui/cotrn00"),
            entry("COTRN01C", CardDemoConstants.TRAN_TRAN_VIEW, "/ui/cotrn01"),
            entry("COTRN02C", CardDemoConstants.TRAN_TRAN_ADD, "/ui/cotrn02"),
            entry("CORPT00C", CardDemoConstants.TRAN_TRAN_REPORT, "/ui/corpt00"),
            entry("COBIL00C", CardDemoConstants.TRAN_BILL_PAY, "/ui/cobil00"),
            entry("COPAUS0C", CardDemoConstants.TRAN_AUTH_LIST, "/ui/copaus0"),

            // Admin Menu options (COADM02Y.cpy)
            entry("COUSR00C", CardDemoConstants.TRAN_USER_LIST, "/ui/cousr00"),
            entry("COUSR01C", CardDemoConstants.TRAN_USER_ADD, "/ui/cousr01"),
            entry("COUSR02C", CardDemoConstants.TRAN_USER_UPDATE, "/ui/cousr02"),
            entry("COUSR03C", CardDemoConstants.TRAN_USER_DELETE, "/ui/cousr03"),
            entry("COTRTLIC", CardDemoConstants.TRAN_TRANTYPE_LIST, "/ui/cotrtli"),
            entry("COTRTUPC", CardDemoConstants.TRAN_TRANTYPE_UPDATE, "/ui/cotrtup")
    );

    private MenuProgramRoutes() {
    }

    private static Map.Entry<String, Route> entry(String programName, String tranId, String uiPath) {
        return Map.entry(programName, new Route(programName, tranId, uiPath));
    }

    public static Route resolve(String programName) {
        if (programName == null || programName.isBlank()) {
            return new Route("", "", "/ui/cosgn00");
        }
        String normalized = programName.trim().toUpperCase();
        Route route = ROUTES.get(normalized);
        if (route != null) {
            return route;
        }
        String fallbackSlug = normalized.endsWith("C") && normalized.length() > 1
                ? normalized.substring(0, normalized.length() - 1).toLowerCase()
                : normalized.toLowerCase();
        return new Route(normalized, "", "/ui/" + fallbackSlug);
    }

    public static String uiPathFor(String programName) {
        return resolve(programName).uiPath();
    }

    public static String tranIdFor(String programName) {
        return resolve(programName).tranId();
    }
}
