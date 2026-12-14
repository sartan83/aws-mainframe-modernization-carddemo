package com.carddemo.online.billpay.web;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.online.billpay.BillPaymentConstants;
import com.carddemo.online.billpay.dto.BillPaymentResult;
import com.carddemo.online.billpay.service.BillPaymentService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Locale;

/**
 * Thymeleaf/HTMX web controller mirroring BMS map {@code COBIL00} / {@code COBIL0A}
 * ({@code COBIL00C.cbl}, CICS transaction {@code CB00}) at {@code /ui/cobil00}.
 */
@Controller
@RequestMapping("/ui/cobil00")
public class BillPaymentWebController {

    static final String TEMPLATE_VIEW = "billpay/cobil00";
    static final String HTMX_FRAGMENT = "billpay/cobil00 :: billpay-screen";
    static final String MAIN_MENU_PATH = "/ui/comen01";

    private final BillPaymentService billPaymentService;
    private final CardDemoClock clock;

    public BillPaymentWebController(BillPaymentService billPaymentService, CardDemoClock clock) {
        this.billPaymentService = billPaymentService;
        this.clock = clock;
    }

    @GetMapping
    public String showScreen(
            @RequestParam(name = "acctId", required = false) String acctId,
            @RequestHeader(name = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrInitCommarea(session);
        commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        BillPaymentResult result;
        if (acctId != null && !acctId.isBlank()) {
            result = billPaymentService.lookupAccount(acctId);
        } else {
            result = billPaymentService.clearScreen();
        }

        populateModel(model, result, commarea);
        return resolveView(hxRequest);
    }

    @PostMapping
    public String handleSubmit(
            @RequestParam(name = "acctId", required = false) String acctId,
            @RequestParam(name = "confirm", required = false) String confirm,
            @RequestParam(name = "action", required = false, defaultValue = "ENTER") String action,
            @RequestHeader(name = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrInitCommarea(session);
        String normalizedAction = action == null ? "ENTER" : action.trim().toUpperCase(Locale.ROOT);

        return switch (normalizedAction) {
            case "PF3", "BACK" -> {
                String prevProgram = commarea.getFromProgram();
                String targetProgram = (prevProgram == null || prevProgram.isBlank())
                        ? CardDemoConstants.PGM_MAIN_MENU
                        : prevProgram;
                commarea.setFromTranId(BillPaymentConstants.TRAN_ID);
                commarea.setFromProgram(BillPaymentConstants.PGM_NAME);
                commarea.setToProgram(targetProgram);
                commarea.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);
                yield "redirect:" + resolveReturnPath(targetProgram);
            }
            case "PF4", "CLEAR" -> {
                BillPaymentResult cleared = billPaymentService.clearScreen();
                commarea.setAcctId(null);
                populateModel(model, cleared, commarea);
                yield resolveView(hxRequest);
            }
            case "ENTER" -> {
                BillPaymentResult result = billPaymentService.processBillPayment(acctId, confirm);
                if (result.cleared()) {
                    commarea.setAcctId(null);
                } else if (result.acctId() != null && !result.acctId().isBlank()) {
                    commarea.setAcctId(result.acctId());
                }
                populateModel(model, result, commarea);
                yield resolveView(hxRequest);
            }
            default -> {
                BillPaymentResult invalidKey = new BillPaymentResult(
                        BillPaymentResult.Outcome.VALIDATION_ERROR,
                        acctId == null ? "" : acctId,
                        null,
                        "",
                        confirm == null ? "" : confirm,
                        null,
                        null,
                        CardDemoMessages.MSG_INVALID_KEY,
                        MessageSeverity.ERROR,
                        false,
                        false,
                        false,
                        BillPaymentConstants.FIELD_ACCT_ID,
                        List.of());
                populateModel(model, invalidKey, commarea);
                yield resolveView(hxRequest);
            }
        };
    }

    private void populateModel(Model model, BillPaymentResult result, CardDemoCommarea commarea) {
        model.addAttribute("trnName", BillPaymentConstants.TRAN_ID);
        model.addAttribute("pgmName", BillPaymentConstants.PGM_NAME);
        model.addAttribute("title01", CardDemoConstants.TITLE_01_TRIMMED);
        model.addAttribute("title02", CardDemoConstants.TITLE_02_TRIMMED);
        model.addAttribute("screenTitle", BillPaymentConstants.SCREEN_TITLE);
        model.addAttribute("curDate", clock.formattedDateMmDdYy());
        model.addAttribute("curTime", clock.formattedTimeHhMmSs());
        model.addAttribute("acctId", result.acctId());
        model.addAttribute("currentBalance", result.currentBalance());
        model.addAttribute("formattedBalance", result.formattedBalance());
        model.addAttribute("confirm", result.confirm());
        model.addAttribute("transactionId", result.transactionId());
        model.addAttribute("paidAmount", result.paidAmount());
        model.addAttribute("message", result.message());
        model.addAttribute("messageSeverity", result.severity().name());
        model.addAttribute("focusField", result.focusField());
        model.addAttribute("requiresConfirmation", result.requiresConfirmation());
        model.addAttribute("paymentCompleted", result.paymentCompleted());
        model.addAttribute("commarea", commarea);
    }

    private static String resolveView(String hxRequest) {
        return "true".equalsIgnoreCase(hxRequest) ? HTMX_FRAGMENT : TEMPLATE_VIEW;
    }

    private static String resolveReturnPath(String targetProgram) {
        if (CardDemoConstants.PGM_MAIN_MENU.equalsIgnoreCase(targetProgram)) {
            return MAIN_MENU_PATH;
        }
        if (CardDemoConstants.PGM_SIGNON.equalsIgnoreCase(targetProgram)) {
            return "/ui/cosgn00";
        }
        return "/ui/" + targetProgram.toLowerCase(Locale.ROOT).replaceFirst("c$", "");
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
}
