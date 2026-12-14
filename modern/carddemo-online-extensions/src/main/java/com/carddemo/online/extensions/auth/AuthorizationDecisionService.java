package com.carddemo.online.extensions.auth;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import com.carddemo.online.extensions.mq.CardDemoMessage;
import com.carddemo.online.extensions.mq.CardDemoMessageTransport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Migration of COBOL {@code COPAUA0C.cbl} (CICS transaction {@code CP00}):
 * MQ-triggered authorization decisioning updating {@code pending_auth_summary}
 * and inserting {@code pending_auth_detail} with nine's-complement descending keys.
 */
@Service
public class AuthorizationDecisionService {

    public static final int DEFAULT_MAX_BATCH = 500;
    private static final int NINES_COMPLEMENT_DATE = 99999;
    private static final int NINES_COMPLEMENT_TIME = 999999999;
    private static final DateTimeFormatter YYMMDD = DateTimeFormatter.ofPattern("yyMMdd");
    private static final DateTimeFormatter HHMMSS = DateTimeFormatter.ofPattern("HHmmss");

    private final CardXrefRepository cardXrefRepository;
    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final PendingAuthSummaryRepository summaryRepository;
    private final PendingAuthDetailRepository detailRepository;
    private final CardDemoMessageTransport transport;
    private final CardDemoClock clock;

    public AuthorizationDecisionService(
            CardXrefRepository cardXrefRepository,
            AccountRepository accountRepository,
            CustomerRepository customerRepository,
            PendingAuthSummaryRepository summaryRepository,
            PendingAuthDetailRepository detailRepository,
            CardDemoMessageTransport transport,
            CardDemoClock clock) {
        this.cardXrefRepository = cardXrefRepository;
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.summaryRepository = summaryRepository;
        this.detailRepository = detailRepository;
        this.transport = transport;
        this.clock = clock;
    }

    /**
     * Evaluates an authorization request per {@code COPAUA0C.cbl} rules, updates
     * {@code pending_auth_summary}, and inserts a {@code pending_auth_detail} record
     * whenever the card resolves to an existing account and customer.
     */
    @Transactional
    public AuthorizationResponse decide(AuthorizationRequest request) {
        String cardNum = request.cardNum() == null ? "" : request.cardNum().trim();
        BigDecimal txnAmt = request.transactionAmt() == null
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : request.transactionAmt().setScale(2, RoundingMode.HALF_UP);

        Optional<CardXrefEntity> xrefOpt = cardXrefRepository.findById(cardNum);
        if (xrefOpt.isEmpty()) {
            return declined(request, AuthorizationDeclineReason.REASON_INVALID_CARD);
        }

        CardXrefEntity xref = xrefOpt.get();
        Optional<AccountEntity> acctOpt = accountRepository.findById(xref.getAcctId());
        Optional<CustomerEntity> custOpt = customerRepository.findById(xref.getCustId());
        if (acctOpt.isEmpty() || custOpt.isEmpty()) {
            return declined(request, AuthorizationDeclineReason.REASON_INVALID_CARD);
        }

        AccountEntity account = acctOpt.get();
        CustomerEntity customer = custOpt.get();
        PendingAuthSummaryEntity summary = summaryRepository.findById(account.getAcctId())
                .orElseGet(() -> initializeSummary(account, customer));

        String respCode;
        String respReason;
        String authIdCode;
        BigDecimal approvedAmt;

        if (!"Y".equalsIgnoreCase(account.getActiveStatus())) {
            respCode = AuthorizationDeclineReason.RESP_DECLINED;
            respReason = AuthorizationDeclineReason.REASON_ACCOUNT_CLOSED;
            authIdCode = "      ";
            approvedAmt = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        } else {
            BigDecimal creditLimit = nvl(summary.getCreditLimit());
            BigDecimal creditBalance = nvl(summary.getCreditBalance());
            BigDecimal available = creditLimit.subtract(creditBalance);

            if (txnAmt.compareTo(available) > 0) {
                respCode = AuthorizationDeclineReason.RESP_DECLINED;
                respReason = AuthorizationDeclineReason.REASON_INSUFFICIENT_FUNDS;
                authIdCode = "      ";
                approvedAmt = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            } else {
                respCode = AuthorizationDeclineReason.RESP_APPROVED;
                respReason = AuthorizationDeclineReason.REASON_APPROVED;
                authIdCode = generateAuthIdCode();
                approvedAmt = txnAmt;
            }
        }

        boolean approved = AuthorizationDeclineReason.RESP_APPROVED.equals(respCode);
        if (approved) {
            summary.setApprovedAuthCnt((summary.getApprovedAuthCnt() == null ? 0 : summary.getApprovedAuthCnt()) + 1);
            summary.setApprovedAuthAmt(nvl(summary.getApprovedAuthAmt()).add(approvedAmt));
            summary.setCreditBalance(nvl(summary.getCreditBalance()).add(approvedAmt));
        } else {
            summary.setDeclinedAuthCnt((summary.getDeclinedAuthCnt() == null ? 0 : summary.getDeclinedAuthCnt()) + 1);
            summary.setDeclinedAuthAmt(nvl(summary.getDeclinedAuthAmt()).add(txnAmt));
        }
        summaryRepository.save(summary);

        PendingAuthDetailEntity detail = buildDetail(account.getAcctId(), request, respCode, respReason,
                authIdCode, txnAmt, approvedAmt, approved);
        detailRepository.save(detail);

        return new AuthorizationResponse(
                cardNum,
                request.transactionId(),
                authIdCode.trim(),
                respCode,
                respReason,
                approvedAmt);
    }

    /**
     * Drains up to 500 CSV authorization requests from {@code requestQueue}, runs {@link #decide},
     * and sends CSV replies to each message's {@code replyToQueue} (or {@code defaultReplyQueue}).
     */
    @Transactional
    public List<CardDemoMessage> processQueue(String requestQueue, String defaultReplyQueue) {
        String reqQ = (requestQueue == null || requestQueue.isBlank())
                ? CardDemoMessageTransport.QUEUE_AUTH_REQUEST
                : requestQueue;
        String repQ = (defaultReplyQueue == null || defaultReplyQueue.isBlank())
                ? CardDemoMessageTransport.QUEUE_AUTH_REPLY
                : defaultReplyQueue;

        List<CardDemoMessage> messages = transport.drain(reqQ, DEFAULT_MAX_BATCH);
        List<CardDemoMessage> replies = new ArrayList<>(messages.size());
        for (CardDemoMessage msg : messages) {
            AuthorizationRequest req = AuthorizationRequest.fromCsv(msg.payload());
            AuthorizationResponse resp = decide(req);
            CardDemoMessage reply = CardDemoMessage.reply(msg, repQ, resp.toCsv());
            transport.send(reply.queueName(), reply);
            replies.add(reply);
        }
        return replies;
    }

    public static int computeAuthDate9c(LocalDate date) {
        int yy = date.getYear() % 100;
        int ddd = date.getDayOfYear();
        int yyddd = yy * 1000 + ddd;
        return NINES_COMPLEMENT_DATE - yyddd;
    }

    public static int computeAuthTime9c(LocalTime time) {
        int hhmmss = time.getHour() * 10000 + time.getMinute() * 100 + time.getSecond();
        int millis = time.getNano() / 1_000_000;
        int hhmmssmmm = hhmmss * 1000 + millis;
        return NINES_COMPLEMENT_TIME - hhmmssmmm;
    }

    private PendingAuthSummaryEntity initializeSummary(AccountEntity account, CustomerEntity customer) {
        PendingAuthSummaryEntity s = new PendingAuthSummaryEntity();
        s.setAcctId(account.getAcctId());
        s.setCustId(customer.getCustId());
        s.setAuthStatus("A");
        s.setAcctStatus(account.getActiveStatus() == null ? "" : account.getActiveStatus());
        s.setCreditLimit(nvl(account.getCreditLimit()));
        s.setCashLimit(nvl(account.getCashCreditLimit()));
        s.setCreditBalance(nvl(account.getCurrBal()));
        s.setCashBalance(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        s.setApprovedAuthCnt(0);
        s.setDeclinedAuthCnt(0);
        s.setApprovedAuthAmt(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        s.setDeclinedAuthAmt(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        return s;
    }

    private PendingAuthDetailEntity buildDetail(
            Long acctId,
            AuthorizationRequest request,
            String respCode,
            String respReason,
            String authIdCode,
            BigDecimal txnAmt,
            BigDecimal approvedAmt,
            boolean approved) {
        LocalDate today = clock.today();
        LocalTime now = clock.currentTime();

        PendingAuthDetailEntity d = new PendingAuthDetailEntity();
        d.setAcctId(acctId);
        d.setAuthDate9c(computeAuthDate9c(today));
        d.setAuthTime9c(computeAuthTime9c(now));
        d.setAuthOrigDate(nonBlankOr(request.authDate(), today.format(YYMMDD), 6));
        d.setAuthOrigTime(nonBlankOr(request.authTime(), now.format(HHMMSS), 6));
        d.setCardNum(truncate(request.cardNum(), 16));
        d.setAuthType(truncate(request.authType(), 4));
        d.setCardExpiryDate(truncate(request.cardExpiryDate(), 4));
        d.setMessageType(truncate(request.messageType(), 6));
        d.setMessageSource(truncate(request.messageSource(), 6));
        d.setAuthIdCode(truncate(authIdCode, 6));
        d.setAuthRespCode(respCode);
        d.setAuthRespReason(respReason);
        d.setProcessingCode(truncate(request.processingCode(), 6));
        d.setTransactionAmt(txnAmt);
        d.setApprovedAmt(approvedAmt);
        d.setMerchantCategoryCode(truncate(request.merchantCatgCode(), 4));
        d.setAcquirerCountryCode(truncate(request.acqrCountryCode(), 3));
        d.setPosEntryMode(parseIntSafe(request.posEntryMode()));
        d.setMerchantId(truncate(request.merchantId(), 15));
        d.setMerchantName(truncate(request.merchantName(), 22));
        d.setMerchantCity(truncate(request.merchantCity(), 13));
        d.setMerchantState(truncate(request.merchantState(), 2));
        d.setMerchantZip(truncate(request.merchantZip(), 9));
        d.setTransactionId(truncate(request.transactionId(), 15));
        d.setMatchStatus(approved ? "P" : "D");
        d.setAuthFraud("");
        d.setFraudRptDate("");
        return d;
    }

    private static AuthorizationResponse declined(AuthorizationRequest request, String reason) {
        return new AuthorizationResponse(
                request.cardNum() == null ? "" : request.cardNum().trim(),
                request.transactionId(),
                "",
                AuthorizationDeclineReason.RESP_DECLINED,
                reason,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
    }

    private static String generateAuthIdCode() {
        return String.format("%06d", ThreadLocalRandom.current().nextInt(100000, 1000000));
    }

    private static BigDecimal nvl(BigDecimal v) {
        return v == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : v.setScale(2, RoundingMode.HALF_UP);
    }

    private static String nonBlankOr(String candidate, String fallback, int maxLen) {
        String val = (candidate == null || candidate.isBlank()) ? fallback : candidate.trim();
        return truncate(val, maxLen);
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        String trimmed = s.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    private static Integer parseIntSafe(String s) {
        if (s == null || s.isBlank()) {
            return 0;
        }
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
