package com.carddemo.online.auth.web;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.auth.dto.MenuSelectRequest;
import com.carddemo.online.auth.service.AdminMenuService;
import com.carddemo.online.auth.service.MainMenuService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API controller for {@code COMEN01C} (Main Menu) and {@code COADM01C} (Admin Menu).
 */
@RestController
@RequestMapping("/api/menu")
public class MenuRestController {

    private final MainMenuService mainMenuService;
    private final AdminMenuService adminMenuService;

    public MenuRestController(MainMenuService mainMenuService, AdminMenuService adminMenuService) {
        this.mainMenuService = mainMenuService;
        this.adminMenuService = adminMenuService;
    }

    @GetMapping("/main")
    public ResponseEntity<ScreenResponse> getMainMenu(HttpSession session) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        ScreenResponse response = mainMenuService.displayMenu(commarea);
        SessionCommareaHelper.save(session, response.getCommarea());
        if (response.hasErrors() && CardDemoConstants.PGM_SIGNON.equals(response.getNextScreen())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
        }
        return ResponseEntity.ok(response);
    }

    @PostMapping("/main")
    public ResponseEntity<ScreenResponse> selectMainMenuOption(
            @RequestBody(required = false) MenuSelectRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        String action = request == null ? null : request.action();

        if (isPf3(action)) {
            ScreenResponse signoffResponse = mainMenuService.signoff(commarea);
            SessionCommareaHelper.save(session, signoffResponse.getCommarea());
            return ResponseEntity.ok(signoffResponse);
        }

        if (isUnsupportedAction(action)) {
            ScreenResponse invalidKeyResponse = mainMenuService.invalidKey(commarea);
            SessionCommareaHelper.save(session, invalidKeyResponse.getCommarea());
            return toMenuStatus(invalidKeyResponse);
        }

        String option = request == null ? null : request.option();
        ScreenResponse response = mainMenuService.selectOption(option, commarea);
        SessionCommareaHelper.save(session, response.getCommarea());
        return toMenuStatus(response);
    }

    @GetMapping("/admin")
    public ResponseEntity<ScreenResponse> getAdminMenu(HttpSession session) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        ScreenResponse response = adminMenuService.displayMenu(commarea);
        SessionCommareaHelper.save(session, response.getCommarea());
        return toAdminStatus(response);
    }

    @PostMapping("/admin")
    public ResponseEntity<ScreenResponse> selectAdminMenuOption(
            @RequestBody(required = false) MenuSelectRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        String action = request == null ? null : request.action();

        if (isPf3(action)) {
            ScreenResponse signoffResponse = adminMenuService.signoff(commarea);
            SessionCommareaHelper.save(session, signoffResponse.getCommarea());
            return ResponseEntity.ok(signoffResponse);
        }

        if (isUnsupportedAction(action)) {
            ScreenResponse invalidKeyResponse = adminMenuService.invalidKey(commarea);
            SessionCommareaHelper.save(session, invalidKeyResponse.getCommarea());
            return toAdminStatus(invalidKeyResponse);
        }

        String option = request == null ? null : request.option();
        ScreenResponse response = adminMenuService.selectOption(option, commarea);
        SessionCommareaHelper.save(session, response.getCommarea());
        return toAdminStatus(response);
    }

    private boolean isPf3(String action) {
        if (action == null || action.isBlank()) {
            return false;
        }
        String normalized = action.trim();
        return "PF3".equalsIgnoreCase(normalized) || "F3".equalsIgnoreCase(normalized);
    }

    private boolean isUnsupportedAction(String action) {
        return action != null && !action.isBlank() && !"ENTER".equalsIgnoreCase(action.trim());
    }

    private ResponseEntity<ScreenResponse> toMenuStatus(ScreenResponse response) {
        if (!response.hasErrors()) {
            return ResponseEntity.ok(response);
        }
        if (CardDemoConstants.PGM_SIGNON.equals(response.getNextScreen())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
        }
        boolean adminOnly = response.getFieldErrors().stream()
                .anyMatch(e -> "ADMIN_ONLY_OPTION".equals(e.code()));
        if (adminOnly) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
        }
        return ResponseEntity.badRequest().body(response);
    }

    private ResponseEntity<ScreenResponse> toAdminStatus(ScreenResponse response) {
        if (!response.hasErrors()) {
            return ResponseEntity.ok(response);
        }
        if (CardDemoConstants.PGM_SIGNON.equals(response.getNextScreen())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
        }
        if (CardDemoConstants.PGM_MAIN_MENU.equals(response.getNextScreen())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
        }
        return ResponseEntity.badRequest().body(response);
    }
}
