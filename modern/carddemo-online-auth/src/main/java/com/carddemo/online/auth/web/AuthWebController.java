package com.carddemo.online.auth.web;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.auth.service.AdminMenuService;
import com.carddemo.online.auth.service.MainMenuService;
import com.carddemo.online.auth.service.SignonService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Thymeleaf/HTMX web controller for {@code COSGN00} (Sign-on), {@code COMEN01} (Main Menu),
 * and {@code COADM01} (Admin Menu), plus root redirect {@code /} -> {@code /ui/cosgn00}.
 */
@Controller
public class AuthWebController {

    private final SignonService signonService;
    private final MainMenuService mainMenuService;
    private final AdminMenuService adminMenuService;

    public AuthWebController(
            SignonService signonService,
            MainMenuService mainMenuService,
            AdminMenuService adminMenuService) {
        this.signonService = signonService;
        this.mainMenuService = mainMenuService;
        this.adminMenuService = adminMenuService;
    }

    @GetMapping("/")
    public String rootRedirect() {
        return "redirect:/ui/cosgn00";
    }

    @GetMapping("/ui/cosgn00")
    public String showSignon(HttpSession session, Model model) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        String flashMessage = model.containsAttribute("message")
                ? String.valueOf(model.getAttribute("message"))
                : "";
        MessageSeverity flashSeverity = model.getAttribute("messageSeverity") instanceof MessageSeverity sev
                ? sev
                : MessageSeverity.INFO;

        ScreenResponse response = signonService.initialScreen(commarea, flashMessage, flashSeverity);
        SessionCommareaHelper.save(session, response.getCommarea());
        populateModel(model, response);
        return "auth/cosgn00";
    }

    @PostMapping("/ui/cosgn00")
    public String submitSignon(
            @RequestParam(name = "userId", required = false) String userId,
            @RequestParam(name = "password", required = false) String password,
            @RequestParam(name = "action", required = false) String action,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);

        if (isPf3(action)) {
            ScreenResponse response = signonService.signoff(commarea);
            SessionCommareaHelper.save(session, response.getCommarea());
            populateModel(model, response);
            return "auth/cosgn00";
        }

        if (isUnsupportedAction(action)) {
            ScreenResponse response = signonService.invalidKey(commarea);
            SessionCommareaHelper.save(session, response.getCommarea());
            populateModel(model, response);
            return "auth/cosgn00";
        }

        ScreenResponse response = signonService.signon(userId, password, commarea);
        SessionCommareaHelper.save(session, response.getCommarea());

        if (!response.hasErrors()) {
            String targetUrl = String.valueOf(response.getFields().get("targetUrl"));
            return "redirect:" + targetUrl;
        }

        populateModel(model, response);
        return "auth/cosgn00";
    }

    @GetMapping("/ui/comen01")
    public String showMainMenu(HttpSession session, Model model) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        ScreenResponse response = mainMenuService.displayMenu(commarea);
        SessionCommareaHelper.save(session, response.getCommarea());

        if (CardDemoConstants.PGM_SIGNON.equals(response.getNextScreen())) {
            return "redirect:/ui/cosgn00";
        }

        String flashMessage = model.containsAttribute("message")
                ? String.valueOf(model.getAttribute("message"))
                : null;
        Object flashSeverity = model.getAttribute("messageSeverity");

        populateModel(model, response);
        if (flashMessage != null && !flashMessage.isBlank()) {
            model.addAttribute("message", flashMessage);
            if (flashSeverity instanceof MessageSeverity sev) {
                model.addAttribute("messageSeverity", sev);
            }
        }
        return "auth/comen01";
    }

    @PostMapping("/ui/comen01")
    public String submitMainMenu(
            @RequestParam(name = "option", required = false) String option,
            @RequestParam(name = "action", required = false) String action,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);

        if (isPf3(action)) {
            ScreenResponse response = mainMenuService.signoff(commarea);
            SessionCommareaHelper.save(session, response.getCommarea());
            redirectAttributes.addFlashAttribute("message", response.getMessage());
            redirectAttributes.addFlashAttribute("messageSeverity", response.getMessageSeverity());
            return "redirect:/ui/cosgn00";
        }

        ScreenResponse response = isUnsupportedAction(action)
                ? mainMenuService.invalidKey(commarea)
                : mainMenuService.selectOption(option, commarea);
        SessionCommareaHelper.save(session, response.getCommarea());

        if (CardDemoConstants.PGM_SIGNON.equals(response.getNextScreen())) {
            return "redirect:/ui/cosgn00";
        }

        if (!response.hasErrors() && !CardDemoConstants.PGM_MAIN_MENU.equals(response.getNextScreen())) {
            String targetUrl = String.valueOf(response.getFields().get("targetUrl"));
            return "redirect:" + targetUrl;
        }

        populateModel(model, response);
        return "auth/comen01";
    }

    @GetMapping("/ui/coadm01")
    public String showAdminMenu(HttpSession session, Model model, RedirectAttributes redirectAttributes) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);
        ScreenResponse response = adminMenuService.displayMenu(commarea);
        SessionCommareaHelper.save(session, response.getCommarea());

        if (CardDemoConstants.PGM_SIGNON.equals(response.getNextScreen())) {
            return "redirect:/ui/cosgn00";
        }
        if (CardDemoConstants.PGM_MAIN_MENU.equals(response.getNextScreen())) {
            redirectAttributes.addFlashAttribute("message", response.getMessage());
            redirectAttributes.addFlashAttribute("messageSeverity", response.getMessageSeverity());
            return "redirect:/ui/comen01";
        }

        populateModel(model, response);
        return "auth/coadm01";
    }

    @PostMapping("/ui/coadm01")
    public String submitAdminMenu(
            @RequestParam(name = "option", required = false) String option,
            @RequestParam(name = "action", required = false) String action,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {
        CardDemoCommarea commarea = SessionCommareaHelper.getOrCreate(session);

        if (isPf3(action)) {
            ScreenResponse response = adminMenuService.signoff(commarea);
            SessionCommareaHelper.save(session, response.getCommarea());
            redirectAttributes.addFlashAttribute("message", response.getMessage());
            redirectAttributes.addFlashAttribute("messageSeverity", response.getMessageSeverity());
            return "redirect:/ui/cosgn00";
        }

        ScreenResponse response = isUnsupportedAction(action)
                ? adminMenuService.invalidKey(commarea)
                : adminMenuService.selectOption(option, commarea);
        SessionCommareaHelper.save(session, response.getCommarea());

        if (CardDemoConstants.PGM_SIGNON.equals(response.getNextScreen())) {
            return "redirect:/ui/cosgn00";
        }
        if (CardDemoConstants.PGM_MAIN_MENU.equals(response.getNextScreen())) {
            redirectAttributes.addFlashAttribute("message", response.getMessage());
            redirectAttributes.addFlashAttribute("messageSeverity", response.getMessageSeverity());
            return "redirect:/ui/comen01";
        }

        if (!response.hasErrors() && !CardDemoConstants.PGM_ADMIN_MENU.equals(response.getNextScreen())) {
            String targetUrl = String.valueOf(response.getFields().get("targetUrl"));
            return "redirect:" + targetUrl;
        }

        populateModel(model, response);
        return "auth/coadm01";
    }

    private void populateModel(Model model, ScreenResponse response) {
        model.addAttribute("screen", response);
        model.addAttribute("commarea", response.getCommarea());
        model.addAttribute("message", response.getMessage());
        model.addAttribute("messageSeverity", response.getMessageSeverity());
        response.getFields().forEach(model::addAttribute);
    }

    private boolean isPf3(String action) {
        if (action == null || action.isBlank()) {
            return false;
        }
        String normalized = action.trim();
        return "PF3".equalsIgnoreCase(normalized) || "F3".equalsIgnoreCase(normalized);
    }

    private boolean isUnsupportedAction(String action) {
        return action != null && !action.isBlank() && !"ENTER".equalsIgnoreCase(action.trim());
    }
}
