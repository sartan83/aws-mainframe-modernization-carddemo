package com.carddemo.online.extensions.auth;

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
 * Thymeleaf/HTMX UI controller for BMS screens {@code COPAU00} ({@code /ui/copau00})
 * and {@code COPAU01} ({@code /ui/copau01}).
 */
@Controller
@RequestMapping("/ui")
public class AuthorizationUiController {

    private final PendingAuthQueryService queryService;
    private final AuthFraudService fraudService;

    public AuthorizationUiController(
            PendingAuthQueryService queryService,
            AuthFraudService fraudService) {
        this.queryService = queryService;
        this.fraudService = fraudService;
    }

    @GetMapping("/copau00")
    public String viewSummary(
            @RequestParam(required = false) Long acctId,
            @RequestParam(defaultValue = "0") int page,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        Long targetAcctId = acctId != null ? acctId : parseAccountId(commarea.getAcctId());
        ScreenResponse response = targetAcctId == null
                ? queryService.getSummaryScreen(null, 0, commarea)
                : queryService.getSummaryScreen(targetAcctId, page, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        model.addAttribute("screen", response);
        model.addAttribute("fields", response.getFields());
        return "extensions/copau00";
    }

    @PostMapping("/copau00")
    public String submitSummary(
            @RequestParam(required = false) Long acctId,
            @RequestParam(defaultValue = "0") int page,
            HttpSession session,
            Model model) {
        return viewSummary(acctId, page, session, model);
    }

    @GetMapping("/copau01")
    public String viewDetail(
            @RequestParam Long acctId,
            @RequestParam int authDate9c,
            @RequestParam int authTime9c,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = queryService.getDetailScreen(acctId, authDate9c, authTime9c, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        model.addAttribute("screen", response);
        model.addAttribute("fields", response.getFields());
        return "extensions/copau01";
    }

    @GetMapping("/copau01/next")
    public String nextDetail(
            @RequestParam Long acctId,
            @RequestParam int authDate9c,
            @RequestParam int authTime9c,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        ScreenResponse response = queryService.getNextDetailScreen(acctId, authDate9c, authTime9c, commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        model.addAttribute("screen", response);
        model.addAttribute("fields", response.getFields());
        return "extensions/copau01";
    }

    @PostMapping("/copau01/fraud")
    public String toggleFraud(
            @RequestParam Long acctId,
            @RequestParam int authDate9c,
            @RequestParam int authTime9c,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getCommarea(session);
        AuthFraudService.FraudToggleResult result = fraudService.toggleFraud(acctId, authDate9c, authTime9c);
        ScreenResponse refreshed = queryService.getDetailScreen(acctId, authDate9c, authTime9c, commarea);
        ScreenResponse withMsg = ScreenResponse.builder(PendingAuthQueryService.SCREEN_DETAIL)
                .message(result.message())
                .messageSeverity(result.success() ? MessageSeverity.SUCCESS : MessageSeverity.ERROR)
                .commarea(refreshed.getCommarea())
                .fields(refreshed.getFields())
                .build();
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, withMsg.getCommarea());
        model.addAttribute("screen", withMsg);
        model.addAttribute("fields", withMsg.getFields());
        return "extensions/copau01";
    }

    private static CardDemoCommarea getCommarea(HttpSession session) {
        Object attr = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        return attr instanceof CardDemoCommarea c ? c : new CardDemoCommarea();
    }

    private static Long parseAccountId(String acctId) {
        if (acctId == null || acctId.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(acctId.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
