package com.carddemo.online.cards.web;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.cards.model.CardDetailRequest;
import com.carddemo.online.cards.model.CardListRequest;
import com.carddemo.online.cards.model.CardScreenConstants;
import com.carddemo.online.cards.model.CardUpdateRequest;
import com.carddemo.online.cards.service.CardDetailService;
import com.carddemo.online.cards.service.CardListService;
import com.carddemo.online.cards.service.CardUpdateService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Thymeleaf + HTMX web controller mirroring BMS maps
 * {@code COCRDLI} ({@code /ui/cocrdli}), {@code COCRDSL} ({@code /ui/cocrdsl}),
 * and {@code COCRDUP} ({@code /ui/cocrdup}).
 */
@Controller
public class CardWebController {

    private final CardListService cardListService;
    private final CardDetailService cardDetailService;
    private final CardUpdateService cardUpdateService;

    public CardWebController(
            CardListService cardListService,
            CardDetailService cardDetailService,
            CardUpdateService cardUpdateService) {
        this.cardListService = cardListService;
        this.cardDetailService = cardDetailService;
        this.cardUpdateService = cardUpdateService;
    }

    // -------------------------------------------------------------------------
    // COCRDLI — Credit Card List (/ui/cocrdli)
    // -------------------------------------------------------------------------

    @GetMapping("/ui/cocrdli")
    public String showCardList(
            @RequestParam(name = "acctId", required = false) String acctId,
            @RequestParam(name = "cardNum", required = false) String cardNum,
            @RequestParam(name = "page", required = false) Integer page,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response;
        if (acctId != null || cardNum != null || page != null) {
            response = cardListService.process(
                    new CardListRequest(acctId, cardNum, page, CardScreenConstants.AID_ENTER, List.of(), List.of(), List.of()),
                    commarea);
        } else {
            response = cardListService.openScreen(commarea);
        }
        saveCommarea(session, response.getCommarea());
        populateModel(model, response);
        return "cards/cocrdli";
    }

    @PostMapping("/ui/cocrdli")
    public String submitCardList(
            @RequestParam(name = "acctId", required = false) String acctId,
            @RequestParam(name = "cardNum", required = false) String cardNum,
            @RequestParam(name = "pageNumber", required = false) Integer pageNumber,
            @RequestParam(name = "action", required = false, defaultValue = CardScreenConstants.AID_ENTER) String action,
            @RequestParam(name = "rowSelection", required = false) List<String> rowSelections,
            @RequestParam(name = "rowCardNum", required = false) List<String> rowCardNums,
            @RequestParam(name = "rowAcctId", required = false) List<String> rowAcctIds,
            @RequestHeader(name = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse servletResponse,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        CardListRequest request = new CardListRequest(
                acctId,
                cardNum,
                pageNumber,
                action,
                rowSelections == null ? List.of() : rowSelections,
                rowCardNums == null ? List.of() : rowCardNums,
                rowAcctIds == null ? List.of() : rowAcctIds);

        ScreenResponse response = cardListService.process(request, commarea);
        saveCommarea(session, response.getCommarea());

        if (!CardScreenConstants.SCREEN_CARD_LIST.equals(response.getNextScreen())) {
            return redirectOrHtmx(response.getNextScreen(), hxRequest, servletResponse);
        }

        populateModel(model, response);
        return "cards/cocrdli";
    }

    // -------------------------------------------------------------------------
    // COCRDSL — Credit Card Detail View (/ui/cocrdsl)
    // -------------------------------------------------------------------------

    @GetMapping("/ui/cocrdsl")
    public String showCardDetail(
            @RequestParam(name = "acctId", required = false) String acctId,
            @RequestParam(name = "cardNum", required = false) String cardNum,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response;
        if (acctId != null || cardNum != null) {
            response = cardDetailService.process(
                    new CardDetailRequest(acctId, cardNum, CardScreenConstants.AID_ENTER),
                    commarea);
        } else {
            response = cardDetailService.openScreen(commarea);
        }
        saveCommarea(session, response.getCommarea());
        populateModel(model, response);
        return "cards/cocrdsl";
    }

    @PostMapping("/ui/cocrdsl")
    public String submitCardDetail(
            @RequestParam(name = "acctId", required = false) String acctId,
            @RequestParam(name = "cardNum", required = false) String cardNum,
            @RequestParam(name = "action", required = false, defaultValue = CardScreenConstants.AID_ENTER) String action,
            @RequestHeader(name = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse servletResponse,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = cardDetailService.process(
                new CardDetailRequest(acctId, cardNum, action), commarea);
        saveCommarea(session, response.getCommarea());

        if (!CardScreenConstants.SCREEN_CARD_VIEW.equals(response.getNextScreen())) {
            return redirectOrHtmx(response.getNextScreen(), hxRequest, servletResponse);
        }

        populateModel(model, response);
        return "cards/cocrdsl";
    }

    // -------------------------------------------------------------------------
    // COCRDUP — Credit Card Update (/ui/cocrdup)
    // -------------------------------------------------------------------------

    @GetMapping("/ui/cocrdup")
    public String showCardUpdate(
            @RequestParam(name = "acctId", required = false) String acctId,
            @RequestParam(name = "cardNum", required = false) String cardNum,
            HttpSession session,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response;
        if (acctId != null && !acctId.isBlank() && cardNum != null && !cardNum.isBlank()) {
            commarea.setFromProgram(CardScreenConstants.PGM_CARD_LIST);
            commarea.setAcctId(acctId.trim());
            commarea.setCardNum(cardNum.trim());
            response = cardUpdateService.openScreen(commarea);
        } else {
            response = cardUpdateService.openScreen(commarea);
        }
        saveCommarea(session, response.getCommarea());
        populateModel(model, response);
        return "cards/cocrdup";
    }

    @PostMapping("/ui/cocrdup")
    public String submitCardUpdate(
            @RequestParam(name = "acctId", required = false) String acctId,
            @RequestParam(name = "cardNum", required = false) String cardNum,
            @RequestParam(name = "embossedName", required = false) String embossedName,
            @RequestParam(name = "activeStatus", required = false) String activeStatus,
            @RequestParam(name = "expiryMonth", required = false) String expiryMonth,
            @RequestParam(name = "expiryYear", required = false) String expiryYear,
            @RequestParam(name = "expiryDay", required = false) String expiryDay,
            @RequestParam(name = "action", required = false, defaultValue = CardScreenConstants.AID_ENTER) String action,
            @RequestHeader(name = "HX-Request", required = false) String hxRequest,
            HttpSession session,
            HttpServletResponse servletResponse,
            Model model) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        CardUpdateRequest request = new CardUpdateRequest(
                acctId, cardNum, embossedName, activeStatus, expiryMonth, expiryYear, expiryDay, action, null);
        ScreenResponse response = cardUpdateService.process(request, commarea);
        saveCommarea(session, response.getCommarea());

        if (!CardScreenConstants.SCREEN_CARD_UPDATE.equals(response.getNextScreen())) {
            return redirectOrHtmx(response.getNextScreen(), hxRequest, servletResponse);
        }

        populateModel(model, response);
        return "cards/cocrdup";
    }

    private static String redirectOrHtmx(String target, String hxRequest, HttpServletResponse servletResponse) {
        if ("true".equalsIgnoreCase(hxRequest)) {
            servletResponse.setHeader("HX-Redirect", target);
        }
        return "redirect:" + target;
    }

    private static void populateModel(Model model, ScreenResponse response) {
        model.addAttribute("screen", response);
        response.getFields().forEach(model::addAttribute);
        model.addAttribute("hasErrors", response.hasErrors());
        model.addAttribute("fieldErrors", response.getFieldErrors());
    }

    private static CardDemoCommarea getOrCreateCommarea(HttpSession session) {
        Object existing = session.getAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY);
        if (existing instanceof CardDemoCommarea commarea) {
            return commarea;
        }
        CardDemoCommarea commarea = new CardDemoCommarea();
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);
        return commarea;
    }

    private static void saveCommarea(HttpSession session, CardDemoCommarea commarea) {
        if (commarea != null) {
            session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);
        }
    }
}
