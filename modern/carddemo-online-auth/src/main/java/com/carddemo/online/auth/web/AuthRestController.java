package com.carddemo.online.auth.web;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.auth.dto.SignonRequest;
import com.carddemo.online.auth.service.SignonService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API controller for {@code COSGN00C} sign-on and sign-off.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthRestController {

    private final SignonService signonService;

    public AuthRestController(SignonService signonService) {
        this.signonService = signonService;
    }

    @GetMapping("/signon")
    public ResponseEntity<ScreenResponse> getSignonScreen(HttpSession session) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        ScreenResponse response = signonService.initialScreen(commarea, "", MessageSeverity.INFO);
        SessionCommareaHelper.save(session, response.getCommarea());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/signon")
    public ResponseEntity<ScreenResponse> signon(
            @RequestBody(required = false) SignonRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        String action = request == null ? null : request.action();

        if (action != null && !action.isBlank() && !"ENTER".equalsIgnoreCase(action.trim())) {
            if ("PF3".equalsIgnoreCase(action.trim()) || "F3".equalsIgnoreCase(action.trim())) {
                ScreenResponse signoffResponse = signonService.signoff(commarea);
                SessionCommareaHelper.save(session, signoffResponse.getCommarea());
                return ResponseEntity.ok(signoffResponse);
            }
            ScreenResponse invalidKeyResponse = signonService.invalidKey(commarea);
            SessionCommareaHelper.save(session, invalidKeyResponse.getCommarea());
            return ResponseEntity.badRequest().body(invalidKeyResponse);
        }

        String userId = request == null ? null : request.userId();
        String password = request == null ? null : request.password();
        ScreenResponse response = signonService.signon(userId, password, commarea);
        SessionCommareaHelper.save(session, response.getCommarea());

        if (!response.hasErrors()) {
            return ResponseEntity.ok(response);
        }

        String errorCode = response.getFieldErrors().isEmpty()
                ? ""
                : response.getFieldErrors().getFirst().code();

        HttpStatus status = switch (errorCode) {
            case "USER_NOT_FOUND", "WRONG_PASSWORD" -> HttpStatus.UNAUTHORIZED;
            case "VERIFY_ERROR" -> HttpStatus.INTERNAL_SERVER_ERROR;
            default -> HttpStatus.BAD_REQUEST;
        };
        return ResponseEntity.status(status).body(response);
    }

    @PostMapping("/signoff")
    public ResponseEntity<ScreenResponse> signoff(HttpSession session) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        ScreenResponse response = signonService.signoff(commarea);
        SessionCommareaHelper.save(session, response.getCommarea());
        return ResponseEntity.ok(response);
    }
}
