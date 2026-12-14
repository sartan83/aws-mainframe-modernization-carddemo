package com.carddemo.online.accounts.controller;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.accounts.service.AccountViewService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Thymeleaf + HTMX web controller for Account View ({@code COACTVW} / {@code CAVW}).
 */
@Controller
@RequestMapping("/ui/coactvw")
public class AccountViewWebController {

    private static final String VIEW_NAME = "accounts/coactvw";
    private static final String FRAGMENT_NAME = "accounts/coactvw :: screenContent";

    private final AccountViewService accountViewService;

    public AccountViewWebController(AccountViewService accountViewService) {
        this.accountViewService = accountViewService;
    }

    @GetMapping
    public String showScreen(
            @RequestParam(value = "acctId", required = false) String acctId,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = (acctId != null)
                ? accountViewService.lookupAccount(acctId, commarea)
                : accountViewService.enterScreen(commarea);
        return render(response, session, model, hxRequest);
    }

    @PostMapping
    public String lookupAccount(
            @RequestParam(value = "acctId", required = false) String acctId,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = accountViewService.lookupAccount(acctId, commarea);
        return render(response, session, model, hxRequest);
    }

    @PostMapping("/exit")
    public String exitScreen(HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = accountViewService.exitScreen(commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        return "redirect:/ui/comen01";
    }

    private String render(ScreenResponse response, HttpSession session, Model model, String hxRequest) {
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        model.addAttribute("screen", response);
        model.addAttribute("fields", response.getFields());
        model.addAttribute("account", response.getFields().get("account"));
        model.addAttribute("acctIdInput", response.getFields().getOrDefault("acctIdInput", ""));
        return "true".equalsIgnoreCase(hxRequest) ? FRAGMENT_NAME : VIEW_NAME;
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
