package com.carddemo.online.extensions.mq;

import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.repository.AccountRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Migration of COBOL {@code COACCT01.cbl} (MQ-triggered VSAM account lookup request/reply).
 *
 * <p>Request format: 4-char function ({@code INQA}) + 11-digit account ID.
 * Reply queue default: {@code CARD.DEMO.REPLY.ACCT}.
 */
@Service
public class MqAccountLookupService {

    public static final String FUNC_INQUIRE_ACCOUNT = "INQA";
    public static final int DEFAULT_MAX_BATCH = 500;

    private final AccountRepository accountRepository;
    private final CardDemoMessageTransport transport;

    public MqAccountLookupService(AccountRepository accountRepository, CardDemoMessageTransport transport) {
        this.accountRepository = accountRepository;
        this.transport = transport;
    }

    /**
     * Evaluates a single raw {@code COACCT01} request payload and returns the formatted reply string.
     */
    public AccountLookupResult evaluate(String rawRequest) {
        String safe = rawRequest == null ? "" : rawRequest;
        String func = safe.length() >= 4 ? safe.substring(0, 4) : safe;
        String keyStr = safe.length() >= 15
                ? safe.substring(4, 15)
                : (safe.length() > 4 ? safe.substring(4) : "");
        String paddedKey = String.format("%-11s", keyStr).substring(0, 11);

        Long acctId = parsePositiveAccountId(keyStr.trim());
        if (FUNC_INQUIRE_ACCOUNT.equals(func) && acctId != null && acctId > 0) {
            Optional<AccountEntity> accountOpt = accountRepository.findById(acctId);
            if (accountOpt.isPresent()) {
                AccountEntity acct = accountOpt.get();
                String reply = formatAccountResponse(acct);
                return new AccountLookupResult(true, func, acctId, reply, acct);
            }
            String notFound = "INVALID REQUEST PARAMETERS ACCT ID : " + String.format("%011d", acctId);
            return new AccountLookupResult(false, func, acctId, notFound, null);
        }

        String invalid = "INVALID REQUEST PARAMETERS ACCT ID : " + paddedKey + "FUNCTION : "
                + String.format("%-4s", func).substring(0, 4);
        return new AccountLookupResult(false, func, acctId, invalid, null);
    }

    /**
     * Enqueues a request on {@code CARD.DEMO.REQ.ACCT}, processes it through {@link CardDemoMessageTransport},
     * and returns the reply dequeued from {@code CARD.DEMO.REPLY.ACCT}.
     */
    public CardDemoMessage requestReply(String rawRequest) {
        CardDemoMessage request = CardDemoMessage.request(
                CardDemoMessageTransport.QUEUE_ACCT_REQUEST,
                CardDemoMessageTransport.QUEUE_ACCT_REPLY,
                rawRequest);
        transport.send(CardDemoMessageTransport.QUEUE_ACCT_REQUEST, request);
        List<CardDemoMessage> replies = processQueue(
                CardDemoMessageTransport.QUEUE_ACCT_REQUEST,
                CardDemoMessageTransport.QUEUE_ACCT_REPLY);
        return replies.isEmpty()
                ? CardDemoMessage.reply(request, CardDemoMessageTransport.QUEUE_ACCT_REPLY, "")
                : replies.get(replies.size() - 1);
    }

    /**
     * Drains pending requests from {@code requestQueue} and puts formatted replies on each message's
     * {@code replyToQueue} (or {@code defaultReplyQueue}), mirroring {@code 3000-GET-REQUEST} / {@code 4100-PUT-REPLY}.
     */
    public List<CardDemoMessage> processQueue(String requestQueue, String defaultReplyQueue) {
        String reqQ = (requestQueue == null || requestQueue.isBlank())
                ? CardDemoMessageTransport.QUEUE_ACCT_REQUEST
                : requestQueue;
        String repQ = (defaultReplyQueue == null || defaultReplyQueue.isBlank())
                ? CardDemoMessageTransport.QUEUE_ACCT_REPLY
                : defaultReplyQueue;

        List<CardDemoMessage> requests = transport.drain(reqQ, DEFAULT_MAX_BATCH);
        List<CardDemoMessage> replies = new ArrayList<>(requests.size());
        for (CardDemoMessage req : requests) {
            AccountLookupResult result = evaluate(req.payload());
            CardDemoMessage reply = CardDemoMessage.reply(req, repQ, result.replyPayload());
            transport.send(reply.queueName(), reply);
            replies.add(reply);
        }
        return replies;
    }

    public static String formatAccountResponse(AccountEntity acct) {
        StringBuilder sb = new StringBuilder();
        sb.append("ACCOUNT ID : ").append(String.format("%011d", acct.getAcctId() == null ? 0L : acct.getAcctId()));
        sb.append("ACCOUNT STATUS : ").append(padRight(acct.getActiveStatus(), 1));
        sb.append("BALANCE : ").append(formatSignedAmount(acct.getCurrBal()));
        sb.append("CREDIT LIMIT : ").append(formatSignedAmount(acct.getCreditLimit()));
        sb.append("CASH LIMIT : ").append(formatSignedAmount(acct.getCashCreditLimit()));
        sb.append("OPEN DATE : ").append(padRight(acct.getOpenDate(), 10));
        sb.append("EXPR DATE : ").append(padRight(acct.getExpirationDate(), 10));
        sb.append("REIS DATE : ").append(padRight(acct.getReissueDate(), 10));
        sb.append("CREDIT BAL : ").append(formatSignedAmount(acct.getCurrCycCredit()));
        sb.append("DEBIT BAL : ").append(formatSignedAmount(acct.getCurrCycDebit()));
        sb.append("GROUP ID : ").append(padRight(acct.getGroupId(), 10));
        return sb.toString();
    }

    private static Long parsePositiveAccountId(String s) {
        if (s == null || s.isEmpty() || !s.chars().allMatch(Character::isDigit)) {
            return null;
        }
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String formatSignedAmount(BigDecimal value) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value.setScale(2, RoundingMode.HALF_UP);
        return String.format("%013.2f", v);
    }

    private static String padRight(String s, int length) {
        String safe = s == null ? "" : s;
        if (safe.length() >= length) {
            return safe.substring(0, length);
        }
        return safe + " ".repeat(length - safe.length());
    }

    public record AccountLookupResult(
            boolean found,
            String function,
            Long accountId,
            String replyPayload,
            AccountEntity account) {
    }
}
