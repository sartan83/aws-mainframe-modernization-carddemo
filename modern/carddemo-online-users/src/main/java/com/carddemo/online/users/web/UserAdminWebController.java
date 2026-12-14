package com.carddemo.online.users.web;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.users.UserAdminMessages;
import com.carddemo.online.users.dto.UserAddRequest;
import com.carddemo.online.users.dto.UserDetailDto;
import com.carddemo.online.users.dto.UserSummaryDto;
import com.carddemo.online.users.dto.UserUpdateRequest;
import com.carddemo.online.users.service.UserAddService;
import com.carddemo.online.users.service.UserDeleteService;
import com.carddemo.online.users.service.UserListService;
import com.carddemo.online.users.service.UserUpdateService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Thymeleaf/HTMX web controller mirroring BMS maps {@code COUSR00}–{@code COUSR03}.
 */
@Controller
@RequestMapping("/ui")
public class UserAdminWebController {

    private final UserListService userListService;
    private final UserAddService userAddService;
    private final UserUpdateService userUpdateService;
    private final UserDeleteService userDeleteService;

    public UserAdminWebController(
            UserListService userListService,
            UserAddService userAddService,
            UserUpdateService userUpdateService,
            UserDeleteService userDeleteService) {
        this.userListService = userListService;
        this.userAddService = userAddService;
        this.userUpdateService = userUpdateService;
        this.userDeleteService = userDeleteService;
    }

    // ------------------------------------------------------------------
    // COUSR00 — List Users
    // ------------------------------------------------------------------

    @GetMapping("/cousr00")
    public String showUserList(
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse httpResponse,
            Model model) {
        ScreenResponse response = userListService.enter(getCommarea(session));
        return renderOrRedirect(response, "users/cousr00", UserAdminMessages.PGM_USER_LIST,
                hxRequest, session, httpResponse, model);
    }

    @PostMapping("/cousr00")
    public String handleUserList(
            @RequestParam(defaultValue = "enter") String action,
            @RequestParam(required = false) String searchUserId,
            @RequestParam(required = false) String selectionCode,
            @RequestParam(required = false) String selectedUserId,
            @RequestParam(required = false) List<String> sel,
            @RequestParam(required = false) List<String> rowUserId,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse httpResponse,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = switch (action.toLowerCase()) {
            case "pf3" -> userListService.back(commarea);
            case "pf7" -> userListService.pageBackward(commarea);
            case "pf8" -> userListService.pageForward(commarea);
            case "enter" -> handleListEnter(commarea, searchUserId, selectionCode, selectedUserId, sel, rowUserId);
            default -> userListService.invalidKey(commarea);
        };
        return renderOrRedirect(response, "users/cousr00", UserAdminMessages.PGM_USER_LIST,
                hxRequest, session, httpResponse, model);
    }

    private ScreenResponse handleListEnter(
            CardDemoCommarea commarea,
            String searchUserId,
            String selectionCode,
            String selectedUserId,
            List<String> sel,
            List<String> rowUserId) {
        if (selectionCode != null && !selectionCode.isBlank()
                && selectedUserId != null && !selectedUserId.isBlank()) {
            return userListService.selectLine(commarea, selectionCode, selectedUserId);
        }
        if (sel != null && rowUserId != null) {
            int limit = Math.min(sel.size(), rowUserId.size());
            for (int i = 0; i < limit; i++) {
                String code = sel.get(i);
                String uid = rowUserId.get(i);
                if (code != null && !code.isBlank() && uid != null && !uid.isBlank()) {
                    return userListService.selectLine(commarea, code, uid);
                }
            }
        }
        return userListService.search(commarea, searchUserId);
    }

    // ------------------------------------------------------------------
    // COUSR01 — Add User
    // ------------------------------------------------------------------

    @GetMapping("/cousr01")
    public String showUserAdd(
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse httpResponse,
            Model model) {
        ScreenResponse response = userAddService.enter(getCommarea(session));
        return renderOrRedirect(response, "users/cousr01", UserAdminMessages.PGM_USER_ADD,
                hxRequest, session, httpResponse, model);
    }

    @PostMapping("/cousr01")
    public String handleUserAdd(
            @RequestParam(defaultValue = "enter") String action,
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String firstName,
            @RequestParam(required = false) String lastName,
            @RequestParam(required = false) String password,
            @RequestParam(required = false) String userType,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse httpResponse,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = switch (action.toLowerCase()) {
            case "pf3", "pf12" -> userAddService.back(commarea);
            case "pf4" -> userAddService.clear(commarea);
            case "enter" -> userAddService.addUser(commarea,
                    new UserAddRequest(userId, firstName, lastName, password, userType));
            default -> userAddService.invalidKey(commarea,
                    new UserDetailDto(safe(userId), safe(firstName), safe(lastName), safe(password), safe(userType)));
        };
        return renderOrRedirect(response, "users/cousr01", UserAdminMessages.PGM_USER_ADD,
                hxRequest, session, httpResponse, model);
    }

    // ------------------------------------------------------------------
    // COUSR02 — Update User
    // ------------------------------------------------------------------

    @GetMapping("/cousr02")
    public String showUserUpdate(
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse httpResponse,
            Model model) {
        ScreenResponse response = userUpdateService.enter(getCommarea(session));
        return renderOrRedirect(response, "users/cousr02", UserAdminMessages.PGM_USER_UPDATE,
                hxRequest, session, httpResponse, model);
    }

    @PostMapping("/cousr02")
    public String handleUserUpdate(
            @RequestParam(defaultValue = "enter") String action,
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String firstName,
            @RequestParam(required = false) String lastName,
            @RequestParam(required = false) String password,
            @RequestParam(required = false) String userType,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse httpResponse,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        UserUpdateRequest req = new UserUpdateRequest(userId, firstName, lastName, password, userType);
        ScreenResponse response = switch (action.toLowerCase()) {
            case "enter" -> userUpdateService.fetchUser(commarea, userId);
            case "pf5" -> userUpdateService.updateUser(commarea, req);
            case "pf3" -> userUpdateService.saveAndExit(commarea, req);
            case "pf4" -> userUpdateService.clear(commarea);
            case "pf12" -> userUpdateService.cancel(commarea);
            default -> userUpdateService.invalidKey(commarea,
                    new UserDetailDto(safe(userId), safe(firstName), safe(lastName), safe(password), safe(userType)));
        };
        return renderOrRedirect(response, "users/cousr02", UserAdminMessages.PGM_USER_UPDATE,
                hxRequest, session, httpResponse, model);
    }

    // ------------------------------------------------------------------
    // COUSR03 — Delete User
    // ------------------------------------------------------------------

    @GetMapping("/cousr03")
    public String showUserDelete(
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse httpResponse,
            Model model) {
        ScreenResponse response = userDeleteService.enter(getCommarea(session));
        return renderOrRedirect(response, "users/cousr03", UserAdminMessages.PGM_USER_DELETE,
                hxRequest, session, httpResponse, model);
    }

    @PostMapping("/cousr03")
    public String handleUserDelete(
            @RequestParam(defaultValue = "enter") String action,
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String firstName,
            @RequestParam(required = false) String lastName,
            @RequestParam(required = false) String userType,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse httpResponse,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = switch (action.toLowerCase()) {
            case "enter" -> userDeleteService.fetchUser(commarea, userId);
            case "pf5" -> userDeleteService.deleteUser(commarea, userId);
            case "pf4" -> userDeleteService.clear(commarea);
            case "pf3" -> userDeleteService.back(commarea);
            case "pf12" -> userDeleteService.exit(commarea);
            default -> userDeleteService.invalidKey(commarea,
                    new UserSummaryDto(safe(userId), safe(firstName), safe(lastName), safe(userType)));
        };
        return renderOrRedirect(response, "users/cousr03", UserAdminMessages.PGM_USER_DELETE,
                hxRequest, session, httpResponse, model);
    }

    // ------------------------------------------------------------------
    // Shared helpers
    // ------------------------------------------------------------------

    private String renderOrRedirect(
            ScreenResponse response,
            String templateName,
            String currentProgram,
            String hxRequest,
            HttpSession session,
            HttpServletResponse httpResponse,
            Model model) {
        if (response.getCommarea() != null) {
            session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        }

        String next = response.getNextScreen();
        if (CardDemoConstants.PGM_SIGNON.equals(next)) {
            return "redirect:/ui/cosgn00";
        }
        if (CardDemoConstants.PGM_MAIN_MENU.equals(next) && response.hasErrors()) {
            httpResponse.setStatus(HttpStatus.FORBIDDEN.value());
            model.addAttribute("screen", response);
            model.addAttribute("message", response.getMessage());
            return "users/access-denied";
        }
        if (!currentProgram.equals(next)) {
            return "redirect:" + routeForProgram(next);
        }

        model.addAttribute("screen", response);
        model.addAllAttributes(response.getFields());
        return "true".equalsIgnoreCase(hxRequest) ? templateName + " :: screen" : templateName;
    }

    private String routeForProgram(String program) {
        return switch (program) {
            case CardDemoConstants.PGM_SIGNON -> "/ui/cosgn00";
            case CardDemoConstants.PGM_MAIN_MENU -> "/ui/comen01";
            case CardDemoConstants.PGM_ADMIN_MENU -> "/ui/coadm01";
            case UserAdminMessages.PGM_USER_LIST -> "/ui/cousr00";
            case UserAdminMessages.PGM_USER_ADD -> "/ui/cousr01";
            case UserAdminMessages.PGM_USER_UPDATE -> "/ui/cousr02";
            case UserAdminMessages.PGM_USER_DELETE -> "/ui/cousr03";
            default -> "/ui/coadm01";
        };
    }

    private CardDemoCommarea getCommarea(HttpSession session) {
        Object attr = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        return attr instanceof CardDemoCommarea commarea ? commarea : null;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
