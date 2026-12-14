package com.carddemo.online.users.web;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.ScreenFieldError;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.users.dto.UserAddRequest;
import com.carddemo.online.users.dto.UserSelectionRequest;
import com.carddemo.online.users.dto.UserUpdateRequest;
import com.carddemo.online.users.service.UserAddService;
import com.carddemo.online.users.service.UserDeleteService;
import com.carddemo.online.users.service.UserListService;
import com.carddemo.online.users.service.UserUpdateService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API controller for User Security Administration ({@code COUSR00C}–{@code COUSR03C}).
 */
@RestController
@RequestMapping("/api/users")
public class UserAdminRestController {

    private final UserListService userListService;
    private final UserAddService userAddService;
    private final UserUpdateService userUpdateService;
    private final UserDeleteService userDeleteService;

    public UserAdminRestController(
            UserListService userListService,
            UserAddService userAddService,
            UserUpdateService userUpdateService,
            UserDeleteService userDeleteService) {
        this.userListService = userListService;
        this.userAddService = userAddService;
        this.userUpdateService = userUpdateService;
        this.userDeleteService = userDeleteService;
    }

    @GetMapping
    public ResponseEntity<ScreenResponse> listUsers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String direction,
            HttpSession session) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response;
        if ("next".equalsIgnoreCase(direction) || "pf8".equalsIgnoreCase(direction)) {
            response = userListService.pageForward(commarea);
        } else if ("prev".equalsIgnoreCase(direction) || "pf7".equalsIgnoreCase(direction)) {
            response = userListService.pageBackward(commarea);
        } else if (search != null) {
            response = userListService.search(commarea, search);
        } else {
            response = userListService.enter(commarea);
        }
        saveCommarea(session, response);
        return toResponseEntity(response, HttpStatus.OK);
    }

    @PostMapping("/select")
    public ResponseEntity<ScreenResponse> selectUser(
            @RequestBody UserSelectionRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = userListService.selectLine(
                commarea,
                request == null ? null : request.selectionCode(),
                request == null ? null : request.selectedUserId());
        saveCommarea(session, response);
        return toResponseEntity(response, HttpStatus.OK);
    }

    @GetMapping("/{userId}")
    public ResponseEntity<ScreenResponse> getUser(
            @PathVariable String userId,
            HttpSession session) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = userUpdateService.fetchUser(commarea, userId);
        saveCommarea(session, response);
        return toResponseEntity(response, HttpStatus.OK);
    }

    @PostMapping
    public ResponseEntity<ScreenResponse> addUser(
            @RequestBody UserAddRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = userAddService.addUser(commarea, request);
        saveCommarea(session, response);
        return toResponseEntity(response, HttpStatus.CREATED);
    }

    @PutMapping("/{userId}")
    public ResponseEntity<ScreenResponse> updateUser(
            @PathVariable String userId,
            @RequestBody UserUpdateRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getCommarea(session);
        UserUpdateRequest effective = request == null
                ? new UserUpdateRequest(userId, null, null, null, null)
                : new UserUpdateRequest(
                        (request.userId() == null || request.userId().isBlank()) ? userId : request.userId(),
                        request.firstName(),
                        request.lastName(),
                        request.password(),
                        request.userType());
        ScreenResponse response = userUpdateService.updateUser(commarea, effective);
        saveCommarea(session, response);
        return toResponseEntity(response, HttpStatus.OK);
    }

    @DeleteMapping("/{userId}")
    public ResponseEntity<ScreenResponse> deleteUser(
            @PathVariable String userId,
            HttpSession session) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = userDeleteService.deleteUser(commarea, userId);
        saveCommarea(session, response);
        return toResponseEntity(response, HttpStatus.OK);
    }

    private CardDemoCommarea getCommarea(HttpSession session) {
        Object attr = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        return attr instanceof CardDemoCommarea commarea ? commarea : null;
    }

    private void saveCommarea(HttpSession session, ScreenResponse response) {
        if (response.getCommarea() != null) {
            session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        }
    }

    private ResponseEntity<ScreenResponse> toResponseEntity(ScreenResponse response, HttpStatus successStatus) {
        if (!response.hasErrors()) {
            return ResponseEntity.status(successStatus).body(response);
        }
        if (CardDemoConstants.PGM_SIGNON.equals(response.getNextScreen())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
        }
        if (CardDemoConstants.PGM_MAIN_MENU.equals(response.getNextScreen())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
        }
        if (hasErrorCode(response, "DUPLICATE")) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
        }
        if (hasErrorCode(response, "NOT_FOUND")) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    private boolean hasErrorCode(ScreenResponse response, String code) {
        for (ScreenFieldError error : response.getFieldErrors()) {
            if (code.equals(error.code())) {
                return true;
            }
        }
        return false;
    }
}
