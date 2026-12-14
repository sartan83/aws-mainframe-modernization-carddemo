package com.carddemo.online.extensions.auth;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.AuthFraudReportEntity;
import com.carddemo.online.extensions.mq.CardDemoMessage;
import com.carddemo.online.extensions.mq.CardDemoMessageTransport;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for the Authorization IMS/DB2/MQ module under {@code /api/authorizations/**}:
 * {@code COPAUA0C}, {@code COPAUS0C}, {@code COPAUS1C}, and {@code COPAUS2C}.
 */
@RestController
@RequestMapping("/api/authorizations")
public class AuthorizationRestController {

    private final AuthorizationDecisionService decisionService;
    private final PendingAuthQueryService queryService;
    private final AuthFraudService fraudService;

    public AuthorizationRestController(
            AuthorizationDecisionService decisionService,
            PendingAuthQueryService queryService,
            AuthFraudService fraudService) {
        this.decisionService = decisionService;
        this.queryService = queryService;
        this.fraudService = fraudService;
    }

    @PostMapping("/decide")
    public ResponseEntity<AuthorizationResponse> decide(@RequestBody AuthorizationRequest request) {
        return ResponseEntity.ok(decisionService.decide(request));
    }

    @PostMapping("/process-queue")
    public ResponseEntity<List<CardDemoMessage>> processQueue(
            @RequestParam(defaultValue = CardDemoMessageTransport.QUEUE_AUTH_REQUEST) String requestQueue,
            @RequestParam(defaultValue = CardDemoMessageTransport.QUEUE_AUTH_REPLY) String replyQueue) {
        return ResponseEntity.ok(decisionService.processQueue(requestQueue, replyQueue));
    }

    @GetMapping("/summary/{acctId}")
    public ResponseEntity<ScreenResponse> summary(
            @PathVariable Long acctId,
            @RequestParam(defaultValue = "0") int page,
            HttpSession session) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = queryService.getSummaryScreen(acctId, page, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/detail/{acctId}/{authDate9c}/{authTime9c}")
    public ResponseEntity<ScreenResponse> detail(
            @PathVariable Long acctId,
            @PathVariable int authDate9c,
            @PathVariable int authTime9c,
            HttpSession session) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = queryService.getDetailScreen(acctId, authDate9c, authTime9c, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        if (response.hasErrors()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        }
        return ResponseEntity.ok(response);
    }

    @GetMapping("/detail/{acctId}/{authDate9c}/{authTime9c}/next")
    public ResponseEntity<ScreenResponse> nextDetail(
            @PathVariable Long acctId,
            @PathVariable int authDate9c,
            @PathVariable int authTime9c,
            HttpSession session) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = queryService.getNextDetailScreen(acctId, authDate9c, authTime9c, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/detail/{acctId}/{authDate9c}/{authTime9c}/fraud")
    public ResponseEntity<AuthFraudService.FraudToggleResult> toggleFraud(
            @PathVariable Long acctId,
            @PathVariable int authDate9c,
            @PathVariable int authTime9c) {
        AuthFraudService.FraudToggleResult result = fraudService.toggleFraud(acctId, authDate9c, authTime9c);
        if (!result.success()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(result);
        }
        return ResponseEntity.ok(result);
    }

    @GetMapping("/fraud-reports")
    public ResponseEntity<List<AuthFraudReportEntity>> fraudReports(
            @RequestParam(required = false) Long acctId,
            @RequestParam(required = false) String cardNum) {
        return ResponseEntity.ok(fraudService.listFraudReports(acctId, cardNum));
    }

    private static CardDemoCommarea getCommarea(HttpSession session) {
        Object attr = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        return attr instanceof CardDemoCommarea c ? c : new CardDemoCommarea();
    }
}
