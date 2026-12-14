package com.carddemo.online.billpay.web;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.billpay.BillPaymentConstants;
import com.carddemo.online.billpay.dto.BillPaymentRequest;
import com.carddemo.online.billpay.dto.BillPaymentResult;
import com.carddemo.online.billpay.service.BillPaymentService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API controller for Bill Payment ({@code COBIL00C} / {@code CB00}) under {@code /api/billpay/**}.
 */
@RestController
@RequestMapping("/api/billpay")
public class BillPaymentRestController {

    private final BillPaymentService billPaymentService;

    public BillPaymentRestController(BillPaymentService billPaymentService) {
        this.billPaymentService = billPaymentService;
    }

    @GetMapping("/{acctId}")
    public ResponseEntity<ScreenResponse> lookupAccount(
            @PathVariable("acctId") String acctId,
            HttpSession session) {
        CardDemoCommarea commarea = getOrInitCommarea(session);
        BillPaymentResult result = billPaymentService.lookupAccount(acctId);
        updateCommarea(commarea, result);
        ScreenResponse response = billPaymentService.toScreenResponse(result, commarea);
        return ResponseEntity.status(mapLookupStatus(result.outcome())).body(response);
    }

    @PostMapping({"", "/pay"})
    public ResponseEntity<ScreenResponse> processPayment(
            @RequestBody(required = false) BillPaymentRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getOrInitCommarea(session);
        String acctId = request == null ? null : request.acctId();
        String confirm = request == null ? null : request.confirm();
        BillPaymentResult result = billPaymentService.processBillPayment(acctId, confirm);
        updateCommarea(commarea, result);
        ScreenResponse response = billPaymentService.toScreenResponse(result, commarea);
        return ResponseEntity.status(mapPostStatus(result.outcome())).body(response);
    }

    @PostMapping("/clear")
    public ResponseEntity<ScreenResponse> clearScreen(HttpSession session) {
        CardDemoCommarea commarea = getOrInitCommarea(session);
        BillPaymentResult result = billPaymentService.clearScreen();
        updateCommarea(commarea, result);
        ScreenResponse response = billPaymentService.toScreenResponse(result, commarea);
        return ResponseEntity.ok(response);
    }

    private static HttpStatus mapLookupStatus(BillPaymentResult.Outcome outcome) {
        return switch (outcome) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case VALIDATION_ERROR -> HttpStatus.BAD_REQUEST;
            case NOTHING_TO_PAY, CONFIRMATION_REQUIRED, PAYMENT_SUCCESS, CLEARED -> HttpStatus.OK;
            case DUPLICATE_TRANSACTION -> HttpStatus.CONFLICT;
        };
    }

    private static HttpStatus mapPostStatus(BillPaymentResult.Outcome outcome) {
        return switch (outcome) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case VALIDATION_ERROR, NOTHING_TO_PAY -> HttpStatus.BAD_REQUEST;
            case DUPLICATE_TRANSACTION -> HttpStatus.CONFLICT;
            case CONFIRMATION_REQUIRED, PAYMENT_SUCCESS, CLEARED -> HttpStatus.OK;
        };
    }

    private static CardDemoCommarea getOrInitCommarea(HttpSession session) {
        Object attr = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        if (attr instanceof CardDemoCommarea existing) {
            existing.setToTranId(BillPaymentConstants.TRAN_ID);
            existing.setToProgram(BillPaymentConstants.PGM_NAME);
            existing.setLastMap(BillPaymentConstants.MAP_NAME);
            existing.setLastMapset(BillPaymentConstants.MAPSET_NAME);
            return existing;
        }
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setToTranId(BillPaymentConstants.TRAN_ID);
        commarea.setToProgram(BillPaymentConstants.PGM_NAME);
        commarea.setLastMap(BillPaymentConstants.MAP_NAME);
        commarea.setLastMapset(BillPaymentConstants.MAPSET_NAME);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);
        return commarea;
    }

    private static void updateCommarea(CardDemoCommarea commarea, BillPaymentResult result) {
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);
        if (result.cleared()) {
            commarea.setAcctId(null);
        } else if (result.acctId() != null && !result.acctId().isBlank()) {
            commarea.setAcctId(result.acctId());
        }
    }
}
