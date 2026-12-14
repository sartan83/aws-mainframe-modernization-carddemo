package com.carddemo.online.extensions.trantype;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Thymeleaf/HTMX UI controller for BMS screens {@code COTRTLI} ({@code /ui/cotrtli})
 * and {@code COTRTUP} ({@code /ui/cotrtup}).
 */
@Controller
@RequestMapping("/ui")
public class TransactionTypeUiController {

    private final TransactionTypeService service;

    public TransactionTypeUiController(TransactionTypeService service) {
        this.service = service;
    }

    @GetMapping("/cotrtli")
    public String viewList(
            @RequestParam(required = false) String typeFilter,
            @RequestParam(required = false) String descFilter,
            @RequestParam(defaultValue = "0") int page,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = service.listScreen(typeFilter, descFilter, page, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        model.addAttribute("screen", response);
        model.addAttribute("fields", response.getFields());
        return "extensions/cotrtli";
    }

    @PostMapping("/cotrtli")
    public String submitListAction(
            @RequestParam(required = false) String typeFilter,
            @RequestParam(required = false) String descFilter,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String selectedType,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        if ("D".equalsIgnoreCase(action) && selectedType != null && !selectedType.isBlank()) {
            TransactionTypeService.OperationResult deleteResult = service.delete(selectedType);
            ScreenResponse refreshed = service.listScreen(typeFilter, descFilter, page, commarea);
            ScreenResponse withMsg = ScreenResponse.builder(TransactionTypeService.SCREEN_LIST)
                    .message(deleteResult.message())
                    .messageSeverity(deleteResult.success() ? MessageSeverity.SUCCESS : MessageSeverity.ERROR)
                    .commarea(refreshed.getCommarea())
                    .fields(refreshed.getFields())
                    .build();
            session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, withMsg.getCommarea());
            model.addAttribute("screen", withMsg);
            model.addAttribute("fields", withMsg.getFields());
            return "extensions/cotrtli";
        }
        return viewList(typeFilter, descFilter, page, session, model);
    }

    @GetMapping("/cotrtup")
    public String viewMaintenance(
            @RequestParam(required = false) String tranType,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = service.getMaintenanceScreen(tranType, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        model.addAttribute("screen", response);
        model.addAttribute("fields", response.getFields());
        return "extensions/cotrtup";
    }

    @PostMapping("/cotrtup")
    public String submitMaintenance(
            @RequestParam(defaultValue = "lookup") String action,
            @RequestParam(required = false) String tranType,
            @RequestParam(required = false) String tranTypeDesc,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        TransactionTypeService.OperationResult opResult;
        switch (action.toLowerCase()) {
            case "add" -> opResult = service.create(tranType, tranTypeDesc);
            case "update" -> opResult = service.update(tranType, tranTypeDesc);
            case "delete" -> opResult = service.delete(tranType);
            default -> {
                return viewMaintenance(tranType, session, model);
            }
        }

        ScreenResponse refreshed = service.getMaintenanceScreen(
                "delete".equalsIgnoreCase(action) && opResult.success() ? null : tranType,
                commarea);
        ScreenResponse withMsg = ScreenResponse.builder(TransactionTypeService.SCREEN_MAINT)
                .message(opResult.message())
                .messageSeverity(opResult.success() ? MessageSeverity.SUCCESS : MessageSeverity.ERROR)
                .commarea(refreshed.getCommarea())
                .fields(refreshed.getFields())
                .build();
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, withMsg.getCommarea());
        model.addAttribute("screen", withMsg);
        model.addAttribute("fields", withMsg.getFields());
        return "extensions/cotrtup";
    }

    private static CardDemoCommarea getCommarea(HttpSession session) {
        Object attr = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        return attr instanceof CardDemoCommarea c ? c : new CardDemoCommarea();
    }
}
