package com.carddemo.online.accounts.controller;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.ScreenFieldError;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.accounts.dto.AccountUpdateForm;
import com.carddemo.online.accounts.service.AccountUpdateService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Thymeleaf + HTMX web controller for Account Update ({@code COACTUP} / {@code CAUP}).
 */
@Controller
@RequestMapping("/ui/coactup")
public class AccountUpdateWebController {

    private static final String VIEW_NAME = "accounts/coactup";
    private static final String FRAGMENT_NAME = "accounts/coactup :: screenContent";

    private final AccountUpdateService accountUpdateService;

    public AccountUpdateWebController(AccountUpdateService accountUpdateService) {
        this.accountUpdateService = accountUpdateService;
    }

    @GetMapping
    public String showScreen(
            @RequestParam(value = "acctId", required = false) String acctId,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = (acctId != null)
                ? accountUpdateService.fetchAccount(acctId, commarea)
                : accountUpdateService.enterScreen(commarea);
        return render(response, session, model, hxRequest);
    }

    @PostMapping("/fetch")
    public String fetchAccount(
            @RequestParam(value = "acctId", required = false) String acctId,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = accountUpdateService.fetchAccount(acctId, commarea);
        return render(response, session, model, hxRequest);
    }

    @PostMapping("/validate")
    public String validateChanges(
            @ModelAttribute("form") AccountUpdateForm form,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = accountUpdateService.validateChanges(form, commarea);
        return render(response, session, model, hxRequest);
    }

    @PostMapping("/save")
    public String confirmAndSave(
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = accountUpdateService.confirmAndSave(commarea);
        return render(response, session, model, hxRequest);
    }

    @PostMapping("/cancel")
    public String cancelChanges(
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = accountUpdateService.cancelChanges(commarea);
        return render(response, session, model, hxRequest);
    }

    @PostMapping("/exit")
    public String exitScreen(HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = accountUpdateService.exitScreen(commarea);
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        return "redirect:/ui/comen01";
    }

    private String render(ScreenResponse response, HttpSession session, Model model, String hxRequest) {
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, response.getCommarea());
        model.addAttribute("screen", response);
        model.addAttribute("fields", response.getFields());
        model.addAttribute("form", response.getFields().getOrDefault("form", new AccountUpdateForm()));
        Map<String, String> errorMap = new LinkedHashMap<>();
        for (ScreenFieldError err : response.getFieldErrors()) {
            errorMap.putIfAbsent(err.field(), err.message());
        }
        model.addAttribute("fieldErrorMap", errorMap);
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
