package com.carddemo.online.transactions.web;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.PagingResult;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.transactions.dto.TransactionAddRequest;
import com.carddemo.online.transactions.dto.TransactionReportRequest;
import com.carddemo.online.transactions.service.TransactionAddService;
import com.carddemo.online.transactions.service.TransactionFormatting;
import com.carddemo.online.transactions.service.TransactionListService;
import com.carddemo.online.transactions.service.TransactionReportService;
import com.carddemo.online.transactions.service.TransactionViewService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Thymeleaf / HTMX web controller implementing BMS screens:
 * <ul>
 *   <li>{@code /ui/cotrn00} — {@code COTRN00C} / {@code COTRN00.bms} (List Transactions)</li>
 *   <li>{@code /ui/cotrn01} — {@code COTRN01C} / {@code COTRN01.bms} (View Transaction)</li>
 *   <li>{@code /ui/cotrn02} — {@code COTRN02C} / {@code COTRN02.bms} (Add Transaction)</li>
 *   <li>{@code /ui/corpt00} — {@code CORPT00C} / {@code CORPT00.bms} (Transaction Reports)</li>
 * </ul>
 */
@Controller
@RequestMapping("/ui")
public class TransactionUiController {

    private final TransactionListService listService;
    private final TransactionViewService viewService;
    private final TransactionAddService addService;
    private final TransactionReportService reportService;
    private final CardDemoClock clock;

    public TransactionUiController(
            TransactionListService listService,
            TransactionViewService viewService,
            TransactionAddService addService,
            TransactionReportService reportService,
            CardDemoClock clock) {
        this.listService = listService;
        this.viewService = viewService;
        this.addService = addService;
        this.reportService = reportService;
        this.clock = clock;
    }

    // ==================== COTRN00C — List Transactions ====================

    @GetMapping("/cotrn00")
    public String showTransactionList(
            @RequestParam(name = "searchTranId", required = false) String searchTranId,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = listService.listTransactions(searchTranId, commarea);
        saveCommarea(session, response.getCommarea());
        populateListModel(model, response);
        return "transactions/cotrn00";
    }

    @PostMapping("/cotrn00")
    public String handleTransactionList(
            @RequestParam(name = "action", defaultValue = "enter") String action,
            @RequestParam(name = "searchTranId", required = false) String searchTranId,
            @RequestParam(name = "sel", required = false) List<String> selections,
            @RequestParam(name = "rowTranId", required = false) List<String> rowTranIds,
            @RequestParam(name = "firstTranId", required = false) String firstTranId,
            @RequestParam(name = "lastTranId", required = false) String lastTranId,
            @RequestParam(name = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(name = "hasNext", defaultValue = "false") boolean hasNext,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);

        if ("pf3".equalsIgnoreCase(action)) {
            ScreenResponse resp = listService.returnToMenu(commarea);
            saveCommarea(session, resp.getCommarea());
            return "redirect:/ui/comen01";
        }

        if ("pf7".equalsIgnoreCase(action)) {
            ScreenResponse resp = listService.pageBackward(firstTranId, pageNum, commarea);
            saveCommarea(session, resp.getCommarea());
            if (!resp.getFields().containsKey("page")) {
                // Keep current page displayed alongside boundary message
                ScreenResponse current = listService.listTransactions("", commarea);
                populateListModel(model, current);
                model.addAttribute("message", resp.getMessage());
                model.addAttribute("messageSeverity", resp.getMessageSeverity().name());
                return "transactions/cotrn00";
            }
            populateListModel(model, resp);
            return "transactions/cotrn00";
        }

        if ("pf8".equalsIgnoreCase(action)) {
            ScreenResponse resp = listService.pageForward(lastTranId, pageNum, hasNext, commarea);
            saveCommarea(session, resp.getCommarea());
            if (!resp.getFields().containsKey("page")) {
                ScreenResponse current = listService.listTransactions(firstTranId, commarea);
                populateListModel(model, current);
                model.addAttribute("message", resp.getMessage());
                model.addAttribute("messageSeverity", resp.getMessageSeverity().name());
                return "transactions/cotrn00";
            }
            populateListModel(model, resp);
            return "transactions/cotrn00";
        }

        // Check row selections (SEL0001..SEL0010)
        if (selections != null && rowTranIds != null) {
            int count = Math.min(selections.size(), rowTranIds.size());
            for (int i = 0; i < count; i++) {
                String flag = selections.get(i);
                String rowId = rowTranIds.get(i);
                if (!TransactionFormatting.isBlank(flag) && !TransactionFormatting.isBlank(rowId)) {
                    ScreenResponse selResp = listService.selectTransaction(flag, rowId, commarea);
                    saveCommarea(session, selResp.getCommarea());
                    if (TransactionListService.SCREEN_VIEW.equals(selResp.getNextScreen())) {
                        return "redirect:/ui/cotrn01?tranId=" + rowId.trim();
                    }
                    // Invalid selection: reload list with error message
                    ScreenResponse listResp = listService.listTransactions(searchTranId, commarea);
                    populateListModel(model, listResp);
                    model.addAttribute("message", selResp.getMessage());
                    model.addAttribute("messageSeverity", selResp.getMessageSeverity().name());
                    return "transactions/cotrn00";
                }
            }
        }

        ScreenResponse resp = listService.listTransactions(searchTranId, commarea);
        saveCommarea(session, resp.getCommarea());
        populateListModel(model, resp);
        return "transactions/cotrn00";
    }

    // ==================== COTRN01C — View Transaction ====================

    @GetMapping("/cotrn01")
    public String showTransactionView(
            @RequestParam(name = "tranId", required = false) String tranId,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        String targetTranId = tranId;
        if (TransactionFormatting.isBlank(targetTranId)) {
            Object selected = commarea.getScreenDataValue(TransactionListService.COMMAREA_SELECTED_TRAN_ID);
            if (selected instanceof String s && !s.isBlank()) {
                targetTranId = s;
                commarea.getScreenData().remove(TransactionListService.COMMAREA_SELECTED_TRAN_ID);
            }
        }

        if (!TransactionFormatting.isBlank(targetTranId)) {
            ScreenResponse resp = viewService.viewTransaction(targetTranId, commarea);
            saveCommarea(session, resp.getCommarea());
            populateViewModel(model, resp);
        } else {
            populateHeader(model, CardDemoConstants.TRAN_TRAN_VIEW, TransactionViewService.SCREEN_VIEW);
            model.addAttribute("searchTranId", "");
            model.addAttribute("message", "");
            model.addAttribute("messageSeverity", "INFO");
        }
        return "transactions/cotrn01";
    }

    @PostMapping("/cotrn01")
    public String handleTransactionView(
            @RequestParam(name = "action", defaultValue = "enter") String action,
            @RequestParam(name = "tranId", required = false) String tranId,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);

        if ("pf3".equalsIgnoreCase(action)) {
            ScreenResponse resp = viewService.returnToPrevious(commarea);
            saveCommarea(session, resp.getCommarea());
            return redirectForProgram(resp.getNextScreen());
        }
        if ("pf4".equalsIgnoreCase(action)) {
            ScreenResponse resp = viewService.clearScreen(commarea);
            saveCommarea(session, resp.getCommarea());
            populateViewModel(model, resp);
            return "transactions/cotrn01";
        }
        if ("pf5".equalsIgnoreCase(action)) {
            ScreenResponse resp = viewService.browseTransactions(commarea);
            saveCommarea(session, resp.getCommarea());
            return "redirect:/ui/cotrn00";
        }

        ScreenResponse resp = viewService.viewTransaction(tranId, commarea);
        saveCommarea(session, resp.getCommarea());
        populateViewModel(model, resp);
        return "transactions/cotrn01";
    }

    // ==================== COTRN02C — Add Transaction ====================

    @GetMapping("/cotrn02")
    public String showTransactionAdd(HttpSession session, Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse resp = addService.clearScreen(commarea);
        saveCommarea(session, resp.getCommarea());
        populateAddModel(model, resp);
        return "transactions/cotrn02";
    }

    @PostMapping("/cotrn02")
    public String handleTransactionAdd(
            @RequestParam(name = "action", defaultValue = "enter") String action,
            @ModelAttribute("form") TransactionAddRequest form,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);

        if ("pf3".equalsIgnoreCase(action)) {
            ScreenResponse resp = addService.returnToPrevious(commarea);
            saveCommarea(session, resp.getCommarea());
            return redirectForProgram(resp.getNextScreen());
        }
        if ("pf4".equalsIgnoreCase(action)) {
            ScreenResponse resp = addService.clearScreen(commarea);
            saveCommarea(session, resp.getCommarea());
            populateAddModel(model, resp);
            return "transactions/cotrn02";
        }
        if ("pf5".equalsIgnoreCase(action)) {
            ScreenResponse resp = addService.copyLastTransaction(form.getAcctId(), form.getCardNum(), commarea);
            saveCommarea(session, resp.getCommarea());
            populateAddModel(model, resp);
            return "transactions/cotrn02";
        }

        ScreenResponse resp = addService.addTransaction(form, commarea);
        saveCommarea(session, resp.getCommarea());
        populateAddModel(model, resp);
        return "transactions/cotrn02";
    }

    // ==================== CORPT00C — Transaction Reports ====================

    @GetMapping("/corpt00")
    public String showTransactionReport(HttpSession session, Model model) {
        getOrCreateCommarea(session);
        populateHeader(model, CardDemoConstants.TRAN_TRAN_REPORT, TransactionReportService.SCREEN_REPORT);
        model.addAttribute("form", new TransactionReportRequest());
        model.addAttribute("message", "");
        model.addAttribute("messageSeverity", "INFO");
        return "transactions/corpt00";
    }

    @PostMapping("/corpt00")
    public String handleTransactionReport(
            @RequestParam(name = "action", defaultValue = "enter") String action,
            @ModelAttribute("form") TransactionReportRequest form,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);

        if ("pf3".equalsIgnoreCase(action)) {
            ScreenResponse resp = reportService.returnToMenu(commarea);
            saveCommarea(session, resp.getCommarea());
            return "redirect:/ui/comen01";
        }

        ScreenResponse resp = reportService.submitReportRequest(form, commarea);
        saveCommarea(session, resp.getCommarea());
        populateReportModel(model, resp);
        return "transactions/corpt00";
    }

    // ==================== Model & Session Helpers ====================

    private void populateHeader(Model model, String tranId, String pgmName) {
        model.addAttribute("title01", CardDemoConstants.TITLE_01_TRIMMED);
        model.addAttribute("title02", CardDemoConstants.TITLE_02_TRIMMED);
        model.addAttribute("tranName", tranId);
        model.addAttribute("pgmName", pgmName);
        model.addAttribute("curDate", clock.formattedDateMmDdYy());
        model.addAttribute("curTime", clock.formattedTimeHhMmSs());
    }

    private void populateListModel(Model model, ScreenResponse response) {
        populateHeader(model, CardDemoConstants.TRAN_TRAN_LIST, TransactionListService.SCREEN_LIST);
        model.addAttribute("searchTranId", response.getFields().getOrDefault("searchTranId", ""));
        model.addAttribute("page", response.getFields().getOrDefault("page", PagingResult.empty(TransactionListService.PAGE_SIZE)));
        model.addAttribute("message", response.getMessage());
        model.addAttribute("messageSeverity", response.getMessageSeverity().name());
    }

    private void populateViewModel(Model model, ScreenResponse response) {
        populateHeader(model, CardDemoConstants.TRAN_TRAN_VIEW, TransactionViewService.SCREEN_VIEW);
        model.addAttribute("searchTranId", response.getFields().getOrDefault("searchTranId", ""));
        model.addAttribute("transaction", response.getFields().get("transaction"));
        model.addAttribute("message", response.getMessage());
        model.addAttribute("messageSeverity", response.getMessageSeverity().name());
    }

    private void populateAddModel(Model model, ScreenResponse response) {
        populateHeader(model, CardDemoConstants.TRAN_TRAN_ADD, TransactionAddService.SCREEN_ADD);
        model.addAttribute("form", response.getFields().getOrDefault("form", new TransactionAddRequest()));
        model.addAttribute("transaction", response.getFields().get("transaction"));
        model.addAttribute("message", response.getMessage());
        model.addAttribute("messageSeverity", response.getMessageSeverity().name());
    }

    private void populateReportModel(Model model, ScreenResponse response) {
        populateHeader(model, CardDemoConstants.TRAN_TRAN_REPORT, TransactionReportService.SCREEN_REPORT);
        model.addAttribute("form", response.getFields().getOrDefault("form", new TransactionReportRequest()));
        model.addAttribute("submission", response.getFields().get("submission"));
        model.addAttribute("message", response.getMessage());
        model.addAttribute("messageSeverity", response.getMessageSeverity().name());
    }

    private static String redirectForProgram(String program) {
        if (TransactionListService.SCREEN_LIST.equalsIgnoreCase(program)) {
            return "redirect:/ui/cotrn00";
        }
        return "redirect:/ui/comen01";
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
