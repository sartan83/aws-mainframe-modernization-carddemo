package com.carddemo.online.extensions.mq;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * REST endpoints for MQ request/reply programs ({@code COACCT01}, {@code CODATE01})
 * and transport queue inspection/operations under {@code /api/mq/**}.
 */
@RestController
@RequestMapping("/api/mq")
public class MqRestController {

    private final MqAccountLookupService accountLookupService;
    private final MqDateService dateService;
    private final CardDemoMessageTransport transport;

    public MqRestController(
            MqAccountLookupService accountLookupService,
            MqDateService dateService,
            CardDemoMessageTransport transport) {
        this.accountLookupService = accountLookupService;
        this.dateService = dateService;
        this.transport = transport;
    }

    @PostMapping("/account-lookup")
    public ResponseEntity<Map<String, Object>> accountLookup(@RequestBody AccountLookupRequest body) {
        String raw = body.rawRequest();
        if (raw == null || raw.isBlank()) {
            String func = body.function() == null || body.function().isBlank()
                    ? MqAccountLookupService.FUNC_INQUIRE_ACCOUNT
                    : String.format("%-4s", body.function()).substring(0, 4);
            String key = body.accountId() == null
                    ? "00000000000"
                    : String.format("%011d", body.accountId());
            raw = func + key;
        }

        CardDemoMessage reply = accountLookupService.requestReply(raw);
        MqAccountLookupService.AccountLookupResult evaluated = accountLookupService.evaluate(raw);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("found", evaluated.found());
        response.put("function", evaluated.function());
        response.put("accountId", evaluated.accountId());
        response.put("replyQueue", reply.queueName());
        response.put("correlationId", reply.correlationId());
        response.put("replyPayload", reply.payload());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/date")
    public ResponseEntity<Map<String, Object>> systemDate(@RequestBody(required = false) Map<String, String> body) {
        String raw = body == null ? "" : body.getOrDefault("payload", "");
        CardDemoMessage reply = dateService.requestReply(raw);
        MqDateService.DateReplyResult evaluated = dateService.evaluate();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("systemDate", evaluated.systemDate());
        response.put("systemTime", evaluated.systemTime());
        response.put("replyQueue", reply.queueName());
        response.put("correlationId", reply.correlationId());
        response.put("replyPayload", reply.payload());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/process/account")
    public ResponseEntity<List<CardDemoMessage>> processAccountQueue(
            @RequestParam(defaultValue = CardDemoMessageTransport.QUEUE_ACCT_REQUEST) String requestQueue,
            @RequestParam(defaultValue = CardDemoMessageTransport.QUEUE_ACCT_REPLY) String replyQueue) {
        return ResponseEntity.ok(accountLookupService.processQueue(requestQueue, replyQueue));
    }

    @PostMapping("/process/date")
    public ResponseEntity<List<CardDemoMessage>> processDateQueue(
            @RequestParam(defaultValue = CardDemoMessageTransport.QUEUE_DATE_REQUEST) String requestQueue,
            @RequestParam(defaultValue = CardDemoMessageTransport.QUEUE_DATE_REPLY) String replyQueue) {
        return ResponseEntity.ok(dateService.processQueue(requestQueue, replyQueue));
    }

    @PostMapping("/queues/{queueName}/send")
    public ResponseEntity<CardDemoMessage> sendMessage(
            @PathVariable String queueName,
            @RequestBody SendMessageRequest body) {
        CardDemoMessage msg = new CardDemoMessage(
                queueName,
                body.replyToQueue(),
                body.correlationId(),
                body.messageId(),
                body.payload());
        transport.send(queueName, msg);
        return ResponseEntity.ok(msg);
    }

    @PostMapping("/queues/{queueName}/receive")
    public ResponseEntity<CardDemoMessage> receiveMessage(@PathVariable String queueName) {
        Optional<CardDemoMessage> msg = transport.receive(queueName);
        return msg.map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/queues/{queueName}/depth")
    public ResponseEntity<Map<String, Object>> queueDepth(@PathVariable String queueName) {
        return ResponseEntity.ok(Map.of("queueName", queueName, "depth", transport.depth(queueName)));
    }

    public record AccountLookupRequest(String function, Long accountId, String rawRequest) {
    }

    public record SendMessageRequest(String payload, String replyToQueue, String correlationId, String messageId) {
    }
}
