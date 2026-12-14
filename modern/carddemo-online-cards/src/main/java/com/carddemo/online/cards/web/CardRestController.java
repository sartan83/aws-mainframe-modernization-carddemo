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
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * REST API controller for Credit Card List ({@code COCRDLIC}),
 * Credit Card Detail ({@code COCRDSLC}), and Credit Card Update ({@code COCRDUPC}).
 */
@RestController
@RequestMapping("/api/cards")
public class CardRestController {

    private final CardListService cardListService;
    private final CardDetailService cardDetailService;
    private final CardUpdateService cardUpdateService;

    public CardRestController(
            CardListService cardListService,
            CardDetailService cardDetailService,
            CardUpdateService cardUpdateService) {
        this.cardListService = cardListService;
        this.cardDetailService = cardDetailService;
        this.cardUpdateService = cardUpdateService;
    }

    @GetMapping
    public ResponseEntity<ScreenResponse> listCards(
            @RequestParam(name = "acctId", required = false) String acctId,
            @RequestParam(name = "cardNum", required = false) String cardNum,
            @RequestParam(name = "page", required = false, defaultValue = "1") int page,
            @RequestParam(name = "action", required = false, defaultValue = CardScreenConstants.AID_ENTER) String action,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        CardListRequest request = new CardListRequest(acctId, cardNum, page, action, List.of(), List.of(), List.of());
        ScreenResponse response = cardListService.process(request, commarea);
        saveCommarea(session, response.getCommarea());
        return ResponseEntity.status(resolveListStatus(response)).body(response);
    }

    @PostMapping("/list")
    public ResponseEntity<ScreenResponse> processCardList(
            @RequestBody(required = false) CardListRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = cardListService.process(request, commarea);
        saveCommarea(session, response.getCommarea());
        return ResponseEntity.status(resolveListStatus(response)).body(response);
    }

    @GetMapping("/{cardNum}")
    public ResponseEntity<ScreenResponse> getCardDetail(
            @PathVariable("cardNum") String cardNum,
            @RequestParam(name = "acctId", required = false) String acctId) {
        ScreenResponse response = cardDetailService.findByCardNum(cardNum, acctId);
        return ResponseEntity.status(resolveDetailOrUpdateStatus(response)).body(response);
    }

    @PostMapping("/detail")
    public ResponseEntity<ScreenResponse> searchCardDetail(
            @RequestBody(required = false) CardDetailRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = cardDetailService.process(request, commarea);
        saveCommarea(session, response.getCommarea());
        return ResponseEntity.status(resolveDetailOrUpdateStatus(response)).body(response);
    }

    @PutMapping("/{cardNum}")
    public ResponseEntity<ScreenResponse> updateCard(
            @PathVariable("cardNum") String cardNum,
            @RequestBody(required = false) CardUpdateRequest request) {
        ScreenResponse response = cardUpdateService.updateCardDirect(cardNum, request);
        return ResponseEntity.status(resolveDetailOrUpdateStatus(response)).body(response);
    }

    @PostMapping("/update")
    public ResponseEntity<ScreenResponse> processCardUpdate(
            @RequestBody(required = false) CardUpdateRequest request,
            HttpSession session) {
        CardDemoCommarea commarea = getOrCreateCommarea(session);
        ScreenResponse response = cardUpdateService.process(request, commarea);
        saveCommarea(session, response.getCommarea());
        return ResponseEntity.status(resolveDetailOrUpdateStatus(response)).body(response);
    }

    private static HttpStatus resolveListStatus(ScreenResponse response) {
        if (!response.hasErrors()) {
            return HttpStatus.OK;
        }
        String msg = response.getMessage();
        if (CardScreenConstants.MSG_LIST_NO_RECORDS_FOUND.equals(msg)
                || CardScreenConstants.MSG_LIST_NO_PREV_PAGES.equals(msg)
                || CardScreenConstants.MSG_LIST_NO_MORE_PAGES.equals(msg)) {
            return HttpStatus.OK;
        }
        return HttpStatus.BAD_REQUEST;
    }

    private static HttpStatus resolveDetailOrUpdateStatus(ScreenResponse response) {
        if (!response.hasErrors()) {
            return HttpStatus.OK;
        }
        String msg = response.getMessage();
        if (CardScreenConstants.MSG_DATA_CHANGED_BEFORE_UPDATE.equals(msg)) {
            return HttpStatus.CONFLICT;
        }
        if (CardScreenConstants.MSG_DID_NOT_FIND_ACCTCARD.equals(msg)
                || CardScreenConstants.MSG_DID_NOT_FIND_ACCT.equals(msg)
                || CardScreenConstants.MSG_COULD_NOT_LOCK.equals(msg)) {
            return HttpStatus.NOT_FOUND;
        }
        return HttpStatus.BAD_REQUEST;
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
