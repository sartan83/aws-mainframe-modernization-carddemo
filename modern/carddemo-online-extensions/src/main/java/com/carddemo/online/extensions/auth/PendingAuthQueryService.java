package com.carddemo.online.extensions.auth;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthDetailId;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Migration of COBOL {@code COPAUS0C.cbl} (Pending Authorization Summary, map {@code COPAU00},
 * transaction {@code CPVS}) and {@code COPAUS1C.cbl} (Pending Authorization Detail, map {@code COPAU01},
 * transaction {@code CPVD}).
 */
@Service
public class PendingAuthQueryService {

    public static final int SUMMARY_PAGE_SIZE = 5;
    public static final String SCREEN_SUMMARY = "COPAU00";
    public static final String SCREEN_DETAIL = "COPAU01";

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final PendingAuthSummaryRepository summaryRepository;
    private final PendingAuthDetailRepository detailRepository;
    private final CardDemoClock clock;

    public PendingAuthQueryService(
            AccountRepository accountRepository,
            CustomerRepository customerRepository,
            PendingAuthSummaryRepository summaryRepository,
            PendingAuthDetailRepository detailRepository,
            CardDemoClock clock) {
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.summaryRepository = summaryRepository;
        this.detailRepository = detailRepository;
        this.clock = clock;
    }

    /**
     * Builds the {@code COPAU00} Pending Authorization Summary screen for {@code acctId}
     * with 5 rows per page matching {@code COPAUS0C.cbl}.
     */
    public ScreenResponse getSummaryScreen(Long acctId, int requestedPage, CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea == null ? new CardDemoCommarea() : commarea.copy();
        Map<String, Object> fields = baseHeaderFields("CPVS", "COPAUS0C");

        if (acctId == null || acctId <= 0) {
            fields.put("acctId", "");
            fields.put("rows", List.of());
            fields.put("page", 0);
            fields.put("totalPages", 0);
            fields.put("hasPrevious", false);
            fields.put("hasNext", false);
            return ScreenResponse.builder(SCREEN_SUMMARY)
                    .message("Please enter a valid Account ID")
                    .messageSeverity(MessageSeverity.ERROR)
                    .commarea(state)
                    .fields(fields)
                    .build();
        }

        Optional<AccountEntity> acctOpt = accountRepository.findById(acctId);
        if (acctOpt.isEmpty()) {
            fields.put("acctId", String.format("%011d", acctId));
            fields.put("rows", List.of());
            fields.put("page", 0);
            fields.put("totalPages", 0);
            fields.put("hasPrevious", false);
            fields.put("hasNext", false);
            return ScreenResponse.builder(SCREEN_SUMMARY)
                    .message("Account not found in Account File")
                    .messageSeverity(MessageSeverity.ERROR)
                    .commarea(state)
                    .fields(fields)
                    .build();
        }

        AccountEntity account = acctOpt.get();
        Optional<PendingAuthSummaryEntity> summaryOpt = summaryRepository.findById(acctId);
        CustomerEntity customer = summaryOpt
                .map(PendingAuthSummaryEntity::getCustId)
                .flatMap(customerRepository::findById)
                .orElse(null);

        state.setAcctId(String.format("%011d", acctId));
        if (customer != null) {
            state.setCustId(String.format("%09d", customer.getCustId()));
        }

        fields.put("acctId", String.format("%011d", acctId));
        fields.put("custId", customer == null ? "" : String.format("%09d", customer.getCustId()));
        fields.put("custName", formatCustomerName(customer));
        fields.put("custAddr", customer == null ? "" : nullToEmpty(customer.getAddrLine1()));
        fields.put("custCity", customer == null ? "" : nullToEmpty(customer.getAddrLine3()));
        fields.put("custState", customer == null ? "" : nullToEmpty(customer.getAddrStateCd()));
        fields.put("custZip", customer == null ? "" : nullToEmpty(customer.getAddrZip()));
        fields.put("custPhone", customer == null ? "" : nullToEmpty(customer.getPhoneNum1()));
        fields.put("custSsn", customer == null ? "" : String.valueOf(customer.getSsn()));
        fields.put("ficoScore", customer == null || customer.getFicoCreditScore() == null
                ? "" : String.valueOf(customer.getFicoCreditScore()));

        if (summaryOpt.isPresent()) {
            PendingAuthSummaryEntity s = summaryOpt.get();
            fields.put("acctStatus", nullToEmpty(s.getAcctStatus()));
            fields.put("creditLimit", formatAmt(s.getCreditLimit()));
            fields.put("cashLimit", formatAmt(s.getCashLimit()));
            fields.put("creditBalance", formatAmt(s.getCreditBalance()));
            fields.put("cashBalance", formatAmt(s.getCashBalance()));
            fields.put("approvedAuthCnt", s.getApprovedAuthCnt() == null ? 0 : s.getApprovedAuthCnt());
            fields.put("approvedAuthAmt", formatAmt(s.getApprovedAuthAmt()));
            fields.put("declinedAuthCnt", s.getDeclinedAuthCnt() == null ? 0 : s.getDeclinedAuthCnt());
            fields.put("declinedAuthAmt", formatAmt(s.getDeclinedAuthAmt()));
        } else {
            fields.put("acctStatus", nullToEmpty(account.getActiveStatus()));
            fields.put("creditLimit", formatAmt(account.getCreditLimit()));
            fields.put("cashLimit", formatAmt(account.getCashCreditLimit()));
            fields.put("creditBalance", formatAmt(account.getCurrBal()));
            fields.put("cashBalance", formatAmt(BigDecimal.ZERO));
            fields.put("approvedAuthCnt", 0);
            fields.put("approvedAuthAmt", formatAmt(BigDecimal.ZERO));
            fields.put("declinedAuthCnt", 0);
            fields.put("declinedAuthAmt", formatAmt(BigDecimal.ZERO));
        }

        List<PendingAuthDetailEntity> allDetails =
                detailRepository.findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(acctId);

        if (allDetails.isEmpty()) {
            fields.put("rows", List.of());
            fields.put("page", 0);
            fields.put("totalPages", 0);
            fields.put("hasPrevious", false);
            fields.put("hasNext", false);
            return ScreenResponse.builder(SCREEN_SUMMARY)
                    .message("No Pending Authorizations found for this Account")
                    .messageSeverity(MessageSeverity.INFO)
                    .commarea(state)
                    .fields(fields)
                    .build();
        }

        int totalPages = (allDetails.size() + SUMMARY_PAGE_SIZE - 1) / SUMMARY_PAGE_SIZE;
        String message = "Enter S to View Authorization Details";
        int page = requestedPage;
        if (page < 0) {
            page = 0;
            message = "You are already at the top of the page...";
        } else if (page >= totalPages) {
            page = totalPages - 1;
            message = "You have reached the bottom of the page...";
        }

        int from = page * SUMMARY_PAGE_SIZE;
        int to = Math.min(from + SUMMARY_PAGE_SIZE, allDetails.size());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = from; i < to; i++) {
            rows.add(toSummaryRow(allDetails.get(i)));
        }

        fields.put("rows", rows);
        fields.put("page", page);
        fields.put("totalPages", totalPages);
        fields.put("totalCount", allDetails.size());
        fields.put("hasPrevious", page > 0);
        fields.put("hasNext", page + 1 < totalPages);

        return ScreenResponse.builder(SCREEN_SUMMARY)
                .message(message)
                .messageSeverity(MessageSeverity.INFO)
                .commarea(state)
                .fields(fields)
                .build();
    }

    /**
     * Builds the {@code COPAU01} Pending Authorization Detail screen matching {@code COPAUS1C.cbl}.
     */
    public ScreenResponse getDetailScreen(
            Long acctId,
            int authDate9c,
            int authTime9c,
            CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea == null ? new CardDemoCommarea() : commarea.copy();
        Map<String, Object> fields = baseHeaderFields("CPVD", "COPAUS1C");

        Optional<PendingAuthDetailEntity> detailOpt =
                detailRepository.findById(new PendingAuthDetailId(acctId, authDate9c, authTime9c));
        if (detailOpt.isEmpty()) {
            return ScreenResponse.builder(SCREEN_DETAIL)
                    .message("Authorization Detail not found for Account " + acctId)
                    .messageSeverity(MessageSeverity.ERROR)
                    .commarea(state)
                    .fields(fields)
                    .build();
        }

        PendingAuthDetailEntity detail = detailOpt.get();
        state.setAcctId(String.format("%011d", acctId));
        state.setCardNum(detail.getCardNum());

        populateDetailFields(fields, detail);

        List<PendingAuthDetailEntity> allDetails =
                detailRepository.findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(acctId);
        int currentIndex = findIndex(allDetails, authDate9c, authTime9c);
        boolean hasNext = currentIndex >= 0 && currentIndex + 1 < allDetails.size();
        fields.put("hasNext", hasNext);
        if (hasNext) {
            PendingAuthDetailEntity next = allDetails.get(currentIndex + 1);
            fields.put("nextAuthDate9c", next.getAuthDate9c());
            fields.put("nextAuthTime9c", next.getAuthTime9c());
        }

        return ScreenResponse.builder(SCREEN_DETAIL)
                .messageSeverity(MessageSeverity.INFO)
                .commarea(state)
                .fields(fields)
                .build();
    }

    /**
     * Navigates to the next pending authorization for {@code acctId} (PF8 on {@code COPAU01}).
     */
    public ScreenResponse getNextDetailScreen(
            Long acctId,
            int currentDate9c,
            int currentTime9c,
            CardDemoCommarea commarea) {
        List<PendingAuthDetailEntity> allDetails =
                detailRepository.findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(acctId);
        int currentIndex = findIndex(allDetails, currentDate9c, currentTime9c);
        if (currentIndex >= 0 && currentIndex + 1 < allDetails.size()) {
            PendingAuthDetailEntity next = allDetails.get(currentIndex + 1);
            return getDetailScreen(acctId, next.getAuthDate9c(), next.getAuthTime9c(), commarea);
        }
        ScreenResponse current = getDetailScreen(acctId, currentDate9c, currentTime9c, commarea);
        return ScreenResponse.builder(SCREEN_DETAIL)
                .message("Already at the last Authorization...")
                .messageSeverity(MessageSeverity.INFO)
                .commarea(current.getCommarea())
                .fields(current.getFields())
                .build();
    }

    private Map<String, Object> baseHeaderFields(String tranId, String progName) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tranId", tranId);
        fields.put("progName", progName);
        fields.put("curDate", clock.formattedDateMmDdYy());
        fields.put("curTime", clock.formattedTimeHhMmSs());
        return fields;
    }

    private static Map<String, Object> toSummaryRow(PendingAuthDetailEntity d) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("acctId", d.getAcctId());
        row.put("authDate9c", d.getAuthDate9c());
        row.put("authTime9c", d.getAuthTime9c());
        row.put("cardNum", nullToEmpty(d.getCardNum()));
        row.put("authDate", formatOrigDate(d.getAuthOrigDate()));
        row.put("authTime", formatOrigTime(d.getAuthOrigTime()));
        row.put("authType", nullToEmpty(d.getAuthType()));
        row.put("response", AuthorizationDeclineReason.RESP_APPROVED.equals(d.getAuthRespCode())
                ? "APPROVED" : "DECLINED");
        row.put("respCode", nullToEmpty(d.getAuthRespCode()));
        row.put("respReason", AuthorizationDeclineReason.describe(d.getAuthRespReason()));
        row.put("matchStatus", formatMatchStatus(d.getMatchStatus()));
        row.put("transactionAmt", formatAmt(d.getTransactionAmt()));
        row.put("approvedAmt", formatAmt(d.getApprovedAmt()));
        row.put("merchantName", nullToEmpty(d.getMerchantName()));
        row.put("authFraud", formatFraudStatus(d.getAuthFraud(), d.getFraudRptDate()));
        return row;
    }

    private static void populateDetailFields(Map<String, Object> fields, PendingAuthDetailEntity d) {
        fields.put("acctId", String.format("%011d", d.getAcctId()));
        fields.put("authDate9c", d.getAuthDate9c());
        fields.put("authTime9c", d.getAuthTime9c());
        fields.put("cardNum", nullToEmpty(d.getCardNum()));
        fields.put("authDate", formatOrigDate(d.getAuthOrigDate()));
        fields.put("authTime", formatOrigTime(d.getAuthOrigTime()));
        fields.put("authResp", AuthorizationDeclineReason.RESP_APPROVED.equals(d.getAuthRespCode())
                ? "A" : "D");
        fields.put("authRespLabel", AuthorizationDeclineReason.RESP_APPROVED.equals(d.getAuthRespCode())
                ? "APPROVED" : "DECLINED");
        fields.put("authRespCode", nullToEmpty(d.getAuthRespCode()));
        fields.put("authReason", AuthorizationDeclineReason.describe(d.getAuthRespReason()));
        fields.put("authIdCode", nullToEmpty(d.getAuthIdCode()));
        fields.put("transactionAmt", formatAmt(d.getTransactionAmt()));
        fields.put("approvedAmt", formatAmt(d.getApprovedAmt()));
        fields.put("posEntryMode", d.getPosEntryMode() == null ? "00" : String.format("%02d", d.getPosEntryMode()));
        fields.put("messageSource", nullToEmpty(d.getMessageSource()));
        fields.put("messageType", nullToEmpty(d.getMessageType()));
        fields.put("merchantCatgCode", nullToEmpty(d.getMerchantCategoryCode()));
        fields.put("cardExpiryDate", formatExpiry(d.getCardExpiryDate()));
        fields.put("authType", nullToEmpty(d.getAuthType()));
        fields.put("transactionId", nullToEmpty(d.getTransactionId()));
        fields.put("matchStatus", formatMatchStatus(d.getMatchStatus()));
        fields.put("authFraudCode", nullToEmpty(d.getAuthFraud()));
        fields.put("authFraud", formatFraudStatus(d.getAuthFraud(), d.getFraudRptDate()));
        fields.put("fraudRptDate", nullToEmpty(d.getFraudRptDate()));
        fields.put("merchantId", nullToEmpty(d.getMerchantId()));
        fields.put("merchantName", nullToEmpty(d.getMerchantName()));
        fields.put("merchantCity", nullToEmpty(d.getMerchantCity()));
        fields.put("merchantState", nullToEmpty(d.getMerchantState()));
        fields.put("merchantZip", nullToEmpty(d.getMerchantZip()));
    }

    private static int findIndex(List<PendingAuthDetailEntity> list, int date9c, int time9c) {
        for (int i = 0; i < list.size(); i++) {
            PendingAuthDetailEntity item = list.get(i);
            if (item.getAuthDate9c() != null && item.getAuthDate9c() == date9c
                    && item.getAuthTime9c() != null && item.getAuthTime9c() == time9c) {
                return i;
            }
        }
        return -1;
    }

    private static String formatCustomerName(CustomerEntity c) {
        if (c == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (c.getFirstName() != null && !c.getFirstName().isBlank()) {
            sb.append(c.getFirstName().trim());
        }
        if (c.getMiddleName() != null && !c.getMiddleName().isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(c.getMiddleName().trim());
        }
        if (c.getLastName() != null && !c.getLastName().isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(c.getLastName().trim());
        }
        return sb.toString();
    }

    private static String formatOrigDate(String yymmdd) {
        if (yymmdd == null || yymmdd.trim().length() != 6) {
            return nullToEmpty(yymmdd);
        }
        String s = yymmdd.trim();
        return s.substring(2, 4) + "/" + s.substring(4, 6) + "/" + s.substring(0, 2);
    }

    private static String formatOrigTime(String hhmmss) {
        if (hhmmss == null || hhmmss.trim().length() != 6) {
            return nullToEmpty(hhmmss);
        }
        String s = hhmmss.trim();
        return s.substring(0, 2) + ":" + s.substring(2, 4) + ":" + s.substring(4, 6);
    }

    private static String formatExpiry(String mmyy) {
        if (mmyy == null || mmyy.trim().length() != 4) {
            return nullToEmpty(mmyy);
        }
        String s = mmyy.trim();
        return s.substring(0, 2) + "/" + s.substring(2, 4);
    }

    private static String formatMatchStatus(String code) {
        if (code == null) {
            return "";
        }
        return switch (code.trim().toUpperCase()) {
            case "P" -> "PENDING";
            case "D" -> "DECLINED";
            case "E" -> "EXPIRED";
            case "M" -> "MATCHED";
            default -> code.trim();
        };
    }

    private static String formatFraudStatus(String fraudCode, String rptDate) {
        if ("F".equalsIgnoreCase(nullToEmpty(fraudCode))) {
            return "CONFIRMED" + (rptDate == null || rptDate.isBlank() ? "" : " (" + rptDate.trim() + ")");
        }
        if ("R".equalsIgnoreCase(nullToEmpty(fraudCode))) {
            return "REMOVED" + (rptDate == null || rptDate.isBlank() ? "" : " (" + rptDate.trim() + ")");
        }
        return "NONE";
    }

    private static String formatAmt(BigDecimal value) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value;
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}
