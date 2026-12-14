package com.carddemo.online.extensions.trantype;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.TransactionCategoryEntity;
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

import java.util.List;

/**
 * REST endpoints for DB2 Transaction Type list & maintenance ({@code COTRTLIC}, {@code COTRTUPC})
 * under {@code /api/transaction-types/**}.
 */
@RestController
@RequestMapping("/api/transaction-types")
public class TransactionTypeRestController {

    private final TransactionTypeService service;

    public TransactionTypeRestController(TransactionTypeService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<ScreenResponse> list(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String desc,
            @RequestParam(defaultValue = "0") int page,
            HttpSession session) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = service.listScreen(type, desc, page, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{tranType}")
    public ResponseEntity<TransactionTypeService.TransactionTypeDetail> getByCode(
            @PathVariable String tranType) {
        return service.getByCode(tranType)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<TransactionTypeService.OperationResult> create(
            @RequestBody TransactionTypePayload payload) {
        TransactionTypeService.OperationResult result =
                service.create(payload.tranType(), payload.tranTypeDesc());
        if (!result.success()) {
            HttpStatus status = "DUPLICATE".equals(result.code())
                    ? HttpStatus.CONFLICT
                    : HttpStatus.BAD_REQUEST;
            return ResponseEntity.status(status).body(result);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @PutMapping("/{tranType}")
    public ResponseEntity<TransactionTypeService.OperationResult> update(
            @PathVariable String tranType,
            @RequestBody TransactionTypePayload payload) {
        TransactionTypeService.OperationResult result = service.update(tranType, payload.tranTypeDesc());
        if (!result.success()) {
            HttpStatus status = switch (result.code()) {
                case "NOT_FOUND" -> HttpStatus.NOT_FOUND;
                case "NO_CHANGE" -> HttpStatus.OK;
                default -> HttpStatus.BAD_REQUEST;
            };
            return ResponseEntity.status(status).body(result);
        }
        return ResponseEntity.ok(result);
    }

    @DeleteMapping("/{tranType}")
    public ResponseEntity<TransactionTypeService.OperationResult> delete(@PathVariable String tranType) {
        TransactionTypeService.OperationResult result = service.delete(tranType);
        if (!result.success()) {
            HttpStatus status = switch (result.code()) {
                case "NOT_FOUND" -> HttpStatus.NOT_FOUND;
                case "FK_RESTRICT" -> HttpStatus.CONFLICT;
                default -> HttpStatus.BAD_REQUEST;
            };
            return ResponseEntity.status(status).body(result);
        }
        return ResponseEntity.ok(result);
    }

    @GetMapping("/{tranType}/categories")
    public ResponseEntity<List<TransactionCategoryEntity>> listCategories(@PathVariable String tranType) {
        return ResponseEntity.ok(service.listCategories(tranType));
    }

    @PostMapping("/{tranType}/categories")
    public ResponseEntity<TransactionTypeService.CategoryOperationResult> saveCategory(
            @PathVariable String tranType,
            @RequestBody CategoryPayload payload) {
        TransactionTypeService.CategoryOperationResult result =
                service.saveCategory(tranType, payload.tranCatCd(), payload.tranCatTypeDesc());
        if (!result.success()) {
            HttpStatus status = "NOT_FOUND".equals(result.code())
                    ? HttpStatus.NOT_FOUND
                    : HttpStatus.BAD_REQUEST;
            return ResponseEntity.status(status).body(result);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @DeleteMapping("/{tranType}/categories/{tranCatCd}")
    public ResponseEntity<TransactionTypeService.CategoryOperationResult> deleteCategory(
            @PathVariable String tranType,
            @PathVariable Integer tranCatCd) {
        TransactionTypeService.CategoryOperationResult result = service.deleteCategory(tranType, tranCatCd);
        if (!result.success()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(result);
        }
        return ResponseEntity.ok(result);
    }

    private static CardDemoCommarea getCommarea(HttpSession session) {
        Object attr = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        return attr instanceof CardDemoCommarea c ? c : new CardDemoCommarea();
    }

    public record TransactionTypePayload(String tranType, String tranTypeDesc) {
    }

    public record CategoryPayload(Integer tranCatCd, String tranCatTypeDesc) {
    }
}
