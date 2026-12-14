package com.carddemo.online.transactions.web;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.transactions.dto.TransactionAddRequest;
import com.carddemo.online.transactions.dto.TransactionReportRequest;
import com.carddemo.online.transactions.service.TransactionAddService;
import com.carddemo.online.transactions.service.TransactionListService;
import com.carddemo.online.transactions.service.TransactionReportService;
import com.carddemo.online.transactions.service.TransactionViewService;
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

/**
 * REST API exposing {@code COTRN00C} (list), {@code COTRN01C} (view),
 * {@code COTRN02C} (add / copy last), and {@code CORPT00C} (report request).
 */
@RestController
@RequestMapping("/api")
public class TransactionRestController {

    private final TransactionListService listService;
    private final TransactionViewService viewService;
    private final TransactionAddService addService;
    private final TransactionReportService reportService;

    public TransactionRestController(
            TransactionListService listService,
            TransactionViewService viewService,
            TransactionAddService addService,
            TransactionReportService reportService) {
        this.listService = listService;
        this.viewService = viewService;
        this.addService = addService;
        this.reportService = reportService;
    }

    public record SelectTransactionRequest(String selection, String tranId) {
    }

    @GetMapping("/transactions")
    public ResponseEntity<ScreenResponse> listTransactions(
            @RequestParam(name = "searchTranId", required = false) String searchTranId,
            @RequestParam(name = "direction", defaultValue = "INITIAL") String direction,
            @RequestParam(name = "firstTranId", required = false) String firstTranId,
            @RequestParam(name = "lastTranId", required = false) String lastTranId,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "hasNext", defaultValue = "false") boolean hasNext,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = switch (direction.toUpperCase()) {
            case "FORWARD", "PF8" -> listService.pageForward(lastTranId, page, hasNext, commarea);
            case "BACKWARD", "PF7" -> listService.pageBackward(firstTranId, page, commarea);
            default -> listService.listTransactions(searchTranId, commarea);
        };
        saveCommarea(session, response.getCommarea());
        return response.getMessageSeverity() == MessageSeverity.ERROR
                ? ResponseEntity.badRequest().body(response)
                : ResponseEntity.ok(response);
    }

    @PostMapping("/transactions/select")
    public ResponseEntity<ScreenResponse> selectTransaction(
            @RequestBody SelectTransactionRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = listService.selectTransaction(
                request != null ? request.selection() : null,
                request != null ? request.tranId() : null,
                commarea);
        saveCommarea(session, response.getCommarea());
        return response.getMessageSeverity() == MessageSeverity.ERROR
                ? ResponseEntity.badRequest().body(response)
                : ResponseEntity.ok(response);
    }

    @GetMapping("/transactions/last")
    public ResponseEntity<ScreenResponse> copyLastTransaction(
            @RequestParam(name = "acctId", required = false) String acctId,
            @RequestParam(name = "cardNum", required = false) String cardNum,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = addService.copyLastTransaction(acctId, cardNum, commarea);
        saveCommarea(session, response.getCommarea());
        if (response.getMessageSeverity() == MessageSeverity.ERROR) {
            boolean notFound = response.getFieldErrors().stream()
                    .anyMatch(e -> "NOT_FOUND".equals(e.code()));
            return ResponseEntity.status(notFound ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST).body(response);
        }
        return ResponseEntity.ok(response);
    }

    @GetMapping("/transactions/{tranId}")
    public ResponseEntity<ScreenResponse> viewTransaction(
            @PathVariable("tranId") String tranId,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = viewService.viewTransaction(tranId, commarea);
        saveCommarea(session, response.getCommarea());
        if (response.getMessageSeverity() == MessageSeverity.ERROR) {
            boolean notFound = response.getFieldErrors().stream()
                    .anyMatch(e -> "NOT_FOUND".equals(e.code()));
            return ResponseEntity.status(notFound ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST).body(response);
        }
        return ResponseEntity.ok(response);
    }

    @PostMapping("/transactions")
    public ResponseEntity<ScreenResponse> addTransaction(
            @RequestBody TransactionAddRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = addService.addTransaction(request, commarea);
        saveCommarea(session, response.getCommarea());
        if (response.getMessageSeverity() == MessageSeverity.SUCCESS) {
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        }
        if (response.getMessageSeverity() == MessageSeverity.ERROR) {
            return ResponseEntity.badRequest().body(response);
        }
        return ResponseEntity.ok(response);
    }

    @PostMapping("/reports/transactions")
    public ResponseEntity<ScreenResponse> submitTransactionReport(
            @RequestBody TransactionReportRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = reportService.submitReportRequest(request, commarea);
        saveCommarea(session, response.getCommarea());
        if (response.getMessageSeverity() == MessageSeverity.SUCCESS) {
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
        }
        if (response.getMessageSeverity() == MessageSeverity.ERROR) {
            return ResponseEntity.badRequest().body(response);
        }
        return ResponseEntity.ok(response);
    }

    private static CardDemoCommarea getOrCreateCommarea(HttpSession session) {
        if (session == null) {
            return new CardDemoCommarea();
        }
        Object attr = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        if (attr instanceof CardDemoCommarea existing) {
            return existing;
        }
        CardDemoCommarea created = new CardDemoCommarea();
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, created);
        return created;
    }

    private static void saveCommarea(HttpSession session, CardDemoCommarea commarea) {
        if (session != null && commarea != null) {
            session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);
        }
    }
}
