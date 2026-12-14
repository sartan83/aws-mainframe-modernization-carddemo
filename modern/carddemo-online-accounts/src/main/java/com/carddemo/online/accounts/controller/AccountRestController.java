package com.carddemo.online.accounts.controller;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.accounts.dto.AccountUpdateRequest;
import com.carddemo.online.accounts.service.AccountUpdateService;
import com.carddemo.online.accounts.service.AccountViewService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API controller exposing Account View ({@code COACTVWC}) and Account Update ({@code COACTUPC}).
 */
@RestController
@RequestMapping("/api/accounts")
public class AccountRestController {

    private final AccountViewService accountViewService;
    private final AccountUpdateService accountUpdateService;

    public AccountRestController(
            AccountViewService accountViewService,
            AccountUpdateService accountUpdateService) {
        this.accountViewService = accountViewService;
        this.accountUpdateService = accountUpdateService;
    }

    @GetMapping("/{acctId}")
    public ResponseEntity<ScreenResponse> getAccount(
            @PathVariable("acctId") String acctId,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = accountViewService.lookupAccount(acctId, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        return ResponseEntity.status(resolveStatus(response)).body(response);
    }

    @PutMapping("/{acctId}")
    public ResponseEntity<ScreenResponse> updateAccount(
            @PathVariable("acctId") String acctId,
            @RequestBody AccountUpdateRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = accountUpdateService.updateAccountRest(acctId, request, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        return ResponseEntity.status(resolveStatus(response)).body(response);
    }

    private static HttpStatus resolveStatus(ScreenResponse response) {
        Object code = response.getFields().get("httpStatus");
        if (code instanceof Integer statusCode) {
            HttpStatus resolved = HttpStatus.resolve(statusCode);
            if (resolved != null) {
                return resolved;
            }
        }
        return response.hasErrors() ? HttpStatus.BAD_REQUEST : HttpStatus.OK;
    }

    private static CardDemoCommarea getOrCreateCommarea(HttpSession session) {
        Object existing = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        if (existing instanceof CardDemoCommarea commarea) {
            return commarea;
        }
        CardDemoCommarea created = new CardDemoCommarea();
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, created);
        return created;
    }
}
