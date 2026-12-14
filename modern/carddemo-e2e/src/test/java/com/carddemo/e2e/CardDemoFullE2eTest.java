package com.carddemo.e2e;

import com.carddemo.app.CardDemoApplication;
import com.carddemo.batch.orchestrator.FullBatchCycleService;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.AuthFraudReportRepository;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import com.carddemo.data.repository.TransactionCategoryBalanceRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.data.repository.TransactionTypeRepository;
import com.carddemo.data.repository.UserSecurityRepository;
import com.carddemo.loader.CardDemoDataLoaderService;
import com.carddemo.loader.DataFormat;
import com.carddemo.loader.DataLoadReport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full end-to-end verification suite on a fresh PostgreSQL database loaded via {@code s4.1}:
 * drives every in-scope online flow (REST + Thymeleaf UI) followed by the complete batch cycle
 * ({@code TRANBKP -> COMBTRAN -> POSTTRAN -> INTCALC -> CREASTMT -> TRANREPT}) and verifies
 * final PostgreSQL balances, statements, and reports.
 */
@SpringBootTest(
        classes = CardDemoApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@AutoConfigureMockMvc
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CardDemoFullE2eTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CardDemoDataLoaderService dataLoaderService;

    @Autowired
    private UserSecurityRepository userSecurityRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private CardXrefRepository cardXrefRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransactionCategoryBalanceRepository tcatbalRepository;

    @Autowired
    private TransactionTypeRepository transactionTypeRepository;

    @Autowired
    private PendingAuthSummaryRepository pendingAuthSummaryRepository;

    @Autowired
    private PendingAuthDetailRepository pendingAuthDetailRepository;

    @Autowired
    private AuthFraudReportRepository authFraudReportRepository;

    private String adminUserId;
    private String adminPassword;
    private String regularUserId;
    private String regularPassword;

    private AccountEntity primaryAccount;
    private CardEntity primaryCard;
    private AccountEntity billPayAccount;
    private AccountEntity batchDebitAccount;
    private CardEntity batchDebitCard;
    private AccountEntity batchCreditAccount;
    private CardEntity batchCreditCard;

    @BeforeAll
    void loadFreshSampleDatasets() {
        Path repoRoot = CardDemoDataLoaderService.locateRepoRoot();
        DataLoadReport report = dataLoaderService.cleanAndLoad(repoRoot, DataFormat.EBCDIC);

        assertThat(report.totalRows()).isGreaterThan(0);
        for (String table : CardDemoDataLoaderService.LOAD_ORDER) {
            assertThat(report.tableRowCounts())
                    .as("Expected table '%s' to be loaded", table)
                    .containsKey(table);
            assertThat(report.rowCount(table))
                    .as("Expected table '%s' to have rows", table)
                    .isGreaterThan(0);
        }

        var users = userSecurityRepository.findAll();
        var admin = users.stream()
                .filter(u -> "A".equalsIgnoreCase(u.getUserType().trim()))
                .findFirst()
                .orElseThrow();
        adminUserId = admin.getUserId().trim();
        adminPassword = admin.getPassword().trim();

        var regular = users.stream()
                .filter(u -> "U".equalsIgnoreCase(u.getUserType().trim()))
                .findFirst()
                .orElseThrow();
        regularUserId = regular.getUserId().trim();
        regularPassword = regular.getPassword().trim();

        List<AccountEntity> accounts = accountRepository.findAll().stream()
                .sorted(Comparator.comparing(AccountEntity::getAcctId))
                .toList();
        assertThat(accounts).hasSizeGreaterThanOrEqualTo(4);

        // Select accounts with cards in cardxref for online and batch scenarios
        List<AccountEntity> activeWithCards = accounts.stream()
                .filter(a -> "Y".equalsIgnoreCase(a.getActiveStatus() == null ? "" : a.getActiveStatus().trim()))
                .filter(a -> !cardXrefRepository.findByAcctId(a.getAcctId()).isEmpty())
                .toList();
        assertThat(activeWithCards).hasSizeGreaterThanOrEqualTo(4);

        primaryAccount = activeWithCards.get(0);
        primaryCard = cardRepository.findById(
                cardXrefRepository.findByAcctId(primaryAccount.getAcctId()).getFirst().getCardNum()
        ).orElseThrow();

        billPayAccount = activeWithCards.stream()
                .filter(a -> !a.getAcctId().equals(primaryAccount.getAcctId()))
                .filter(a -> a.getCurrBal() != null && a.getCurrBal().compareTo(BigDecimal.ZERO) > 0)
                .findFirst()
                .orElseThrow();

        List<AccountEntity> remaining = activeWithCards.stream()
                .filter(a -> !a.getAcctId().equals(primaryAccount.getAcctId()))
                .filter(a -> !a.getAcctId().equals(billPayAccount.getAcctId()))
                .toList();
        batchDebitAccount = remaining.get(0);
        batchDebitCard = cardRepository.findById(
                cardXrefRepository.findByAcctId(batchDebitAccount.getAcctId()).getFirst().getCardNum()
        ).orElseThrow();

        batchCreditAccount = remaining.get(1);
        batchCreditCard = cardRepository.findById(
                cardXrefRepository.findByAcctId(batchCreditAccount.getAcctId()).getFirst().getCardNum()
        ).orElseThrow();
    }

    @Test
    @Order(1)
    void signonAndMenusFlowEndToEnd() throws Exception {
        // Root redirects to COSGN00 UI
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cosgn00"));
        mockMvc.perform(get("/ui/cosgn00"))
                .andExpect(status().isOk());

        // Invalid credentials rejected with 401
        mockMvc.perform(post("/api/auth/signon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userId", regularUserId, "password", "WRONGPWD"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.nextScreen").value("COSGN00C"));

        // Regular user sign-on & Main Menu (COMEN01)
        MockHttpSession userSession = signon(regularUserId, regularPassword);
        mockMvc.perform(get("/api/menu/main").session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COMEN01C"));
        mockMvc.perform(get("/ui/comen01").session(userSession))
                .andExpect(status().isOk());

        // Regular user selects option 1 (Account View -> COACTVWC)
        mockMvc.perform(post("/api/menu/main")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("option", "01"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COACTVWC"));

        // Regular user is forbidden from Admin Menu (COADM01)
        mockMvc.perform(get("/api/menu/admin").session(userSession))
                .andExpect(status().isForbidden());

        // Sign-off clears session
        mockMvc.perform(post("/api/auth/signoff").session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COSGN00C"));

        // Admin sign-on & Admin Menu (COADM01)
        MockHttpSession adminSession = signon(adminUserId, adminPassword);
        mockMvc.perform(get("/api/menu/admin").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COADM01C"));
        mockMvc.perform(get("/ui/coadm01").session(adminSession))
                .andExpect(status().isOk());

        // Admin selects option 1 (User List -> COUSR00C)
        mockMvc.perform(post("/api/menu/admin")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("option", "01"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COUSR00C"));
    }

    @Test
    @Order(2)
    void userCrudFlowEndToEnd() throws Exception {
        MockHttpSession adminSession = signon(adminUserId, adminPassword);
        String testUserId = "E2EUSR01";

        // List users + pagination + UI pages
        mockMvc.perform(get("/api/users").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.users").isArray());
        mockMvc.perform(get("/ui/cousr00").session(adminSession)).andExpect(status().isOk());
        mockMvc.perform(get("/ui/cousr01").session(adminSession)).andExpect(status().isOk());
        mockMvc.perform(get("/ui/cousr02").session(adminSession)).andExpect(status().isOk());
        mockMvc.perform(get("/ui/cousr03").session(adminSession)).andExpect(status().isOk());

        // Add user (COUSR01)
        mockMvc.perform(post("/api/users")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userId", testUserId,
                                "firstName", "ALICE",
                                "lastName", "TESTER",
                                "password", "PASS1234",
                                "userType", "U"
                        ))))
                .andExpect(status().isCreated());
        assertThat(userSecurityRepository.findById(testUserId)).isPresent();

        // Fetch user
        mockMvc.perform(get("/api/users/{userId}", testUserId).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.user.firstName").value("ALICE"));

        // Update user (COUSR02)
        mockMvc.perform(put("/api/users/{userId}", testUserId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "userId", testUserId,
                                "firstName", "ALICIA",
                                "lastName", "UPDATED",
                                "password", "PASS5678",
                                "userType", "U"
                        ))))
                .andExpect(status().isOk());
        assertThat(userSecurityRepository.findById(testUserId).orElseThrow().getFirstName().trim())
                .isEqualTo("ALICIA");

        // Delete user (COUSR03)
        mockMvc.perform(delete("/api/users/{userId}", testUserId).session(adminSession))
                .andExpect(status().isOk());
        assertThat(userSecurityRepository.findById(testUserId)).isEmpty();
    }

    @Test
    @Order(3)
    void accountViewAndUpdateFlowEndToEnd() throws Exception {
        MockHttpSession userSession = signon(regularUserId, regularPassword);
        String acctIdStr = formatAcctId(primaryAccount.getAcctId());

        // View account (COACTVW) via REST and UI
        mockMvc.perform(get("/api/accounts/{acctId}", acctIdStr).session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.account.acctId").value(acctIdStr));
        mockMvc.perform(get("/ui/coactvw").session(userSession)).andExpect(status().isOk());
        mockMvc.perform(get("/ui/coactup").session(userSession)).andExpect(status().isOk());

        // Reload fresh account & customer to build a valid full update payload
        AccountEntity acct = accountRepository.findById(primaryAccount.getAcctId()).orElseThrow();
        CardXrefEntity xref = cardXrefRepository.findByAcctId(acct.getAcctId()).getFirst();
        CustomerEntity cust = customerRepository.findById(xref.getCustId()).orElseThrow();

        BigDecimal newCreditLimit = acct.getCreditLimit().add(new BigDecimal("250.00"));
        Map<String, Object> updatePayload = new LinkedHashMap<>();
        updatePayload.put("activeStatus", trimOrDefault(acct.getActiveStatus(), "Y"));
        updatePayload.put("creditLimit", newCreditLimit.toPlainString());
        updatePayload.put("cashCreditLimit", acct.getCashCreditLimit().toPlainString());
        updatePayload.put("currBal", acct.getCurrBal().toPlainString());
        updatePayload.put("currCycCredit", acct.getCurrCycCredit().toPlainString());
        updatePayload.put("currCycDebit", acct.getCurrCycDebit().toPlainString());
        updatePayload.put("openDate", trimOrDefault(acct.getOpenDate(), "2020-01-01"));
        updatePayload.put("expirationDate", trimOrDefault(acct.getExpirationDate(), "2029-12-31"));
        updatePayload.put("reissueDate", trimOrDefault(acct.getReissueDate(), "2024-01-01"));
        updatePayload.put("groupId", trimOrDefault(acct.getGroupId(), "DEFAULT"));
        updatePayload.put("ssn", "123-45-6789");
        updatePayload.put("dob", "1985-05-15");
        updatePayload.put("ficoScore", "720");
        updatePayload.put("firstName", "JOHN");
        updatePayload.put("middleName", "");
        updatePayload.put("lastName", "DOE");
        updatePayload.put("addrLine1", "123 MAIN ST");
        updatePayload.put("addrLine2", "");
        updatePayload.put("addrLine3", "AUSTIN");
        updatePayload.put("addrState", "TX");
        updatePayload.put("addrZip", "78701");
        updatePayload.put("addrCountry", "USA");
        updatePayload.put("phoneNum1", "(512)555-0100");
        updatePayload.put("phoneNum2", "");
        updatePayload.put("govtIssuedId", "DL12345");
        updatePayload.put("eftAccountId", "1234567890");
        updatePayload.put("priCardHolderInd", "Y");

        // Update account (COACTUP)
        mockMvc.perform(put("/api/accounts/{acctId}", acctIdStr)
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(updatePayload)))
                .andExpect(status().isOk());

        AccountEntity updatedAcct = accountRepository.findById(primaryAccount.getAcctId()).orElseThrow();
        assertThat(updatedAcct.getCreditLimit()).isEqualByComparingTo(newCreditLimit);
    }

    @Test
    @Order(4)
    void cardListViewAndUpdateFlowEndToEnd() throws Exception {
        MockHttpSession userSession = signon(regularUserId, regularPassword);
        String acctIdStr = formatAcctId(primaryAccount.getAcctId());
        String cardNum = primaryCard.getCardNum().trim();

        // Card List (COCRDLI) via REST and UI
        mockMvc.perform(get("/api/cards")
                        .param("acctId", acctIdStr)
                        .session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.page.items").isArray());
        mockMvc.perform(get("/ui/cocrdli").session(userSession)).andExpect(status().isOk());
        mockMvc.perform(get("/ui/cocrdsl").session(userSession)).andExpect(status().isOk());
        mockMvc.perform(get("/ui/cocrdup").session(userSession)).andExpect(status().isOk());

        // Card Detail (COCRDSL)
        mockMvc.perform(get("/api/cards/{cardNum}", cardNum)
                        .param("acctId", acctIdStr)
                        .session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.card.cardNum").value(cardNum));

        // Card Update (COCRDUP)
        String[] expParts = primaryCard.getExpirationDate().trim().split("-");
        String updatedName = "ALICE CARDHOLDER";
        Map<String, Object> updateCardPayload = new LinkedHashMap<>();
        updateCardPayload.put("acctId", acctIdStr);
        updateCardPayload.put("cardNum", cardNum);
        updateCardPayload.put("embossedName", updatedName);
        updateCardPayload.put("activeStatus", "Y");
        updateCardPayload.put("expiryMonth", expParts[1]);
        updateCardPayload.put("expiryYear", expParts[0]);
        updateCardPayload.put("expiryDay", expParts[2]);
        updateCardPayload.put("action", "PF5");

        mockMvc.perform(put("/api/cards/{cardNum}", cardNum)
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(updateCardPayload)))
                .andExpect(status().isOk());

        CardEntity reloaded = cardRepository.findById(cardNum).orElseThrow();
        assertThat(reloaded.getEmbossedName().trim()).isEqualTo(updatedName);
    }

    @Test
    @Order(5)
    void transactionListViewAddAndReportFlowEndToEnd() throws Exception {
        MockHttpSession userSession = signon(regularUserId, regularPassword);
        String acctIdStr = formatAcctId(primaryAccount.getAcctId());
        String cardNum = primaryCard.getCardNum().trim();
        long countBefore = transactionRepository.count();

        // List transactions (COTRN00) + pagination + UI
        MvcResult listResult = mockMvc.perform(get("/api/transactions").session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.page.items").isArray())
                .andReturn();
        JsonNode listJson = objectMapper.readTree(listResult.getResponse().getContentAsString());
        JsonNode pageNode = listJson.path("fields").path("page");
        String firstTranId = pageNode.path("items").get(0).path("tranId").asText();
        String lastTranId = pageNode.path("lastKey").asText();
        boolean hasNext = pageNode.path("hasNext").asBoolean();

        if (hasNext && !lastTranId.isBlank()) {
            mockMvc.perform(get("/api/transactions")
                            .param("direction", "FORWARD")
                            .param("lastTranId", lastTranId)
                            .param("page", "1")
                            .param("hasNext", "true")
                            .session(userSession))
                    .andExpect(status().isOk());
        }

        // View transaction (COTRN01)
        mockMvc.perform(get("/api/transactions/{tranId}", firstTranId).session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.transaction.tranId").value(firstTranId));

        // Copy last transaction (PF5 on COTRN02)
        mockMvc.perform(get("/api/transactions/last")
                        .param("acctId", acctIdStr)
                        .session(userSession))
                .andExpect(status().isOk());

        // Add transaction (COTRN02) with confirm = Y
        Map<String, Object> addPayload = new LinkedHashMap<>();
        addPayload.put("acctId", acctIdStr);
        addPayload.put("cardNum", cardNum);
        addPayload.put("tranTypeCd", "01");
        addPayload.put("tranCatCd", "0001");
        addPayload.put("tranSource", "ONLINE");
        addPayload.put("tranDesc", "E2E ONLINE PURCHASE");
        addPayload.put("tranAmt", "+00000042.50");
        addPayload.put("tranOrigDate", "2022-07-11");
        addPayload.put("tranProcDate", "2022-07-11");
        addPayload.put("merchantId", "100001");
        addPayload.put("merchantName", "E2E MERCHANT");
        addPayload.put("merchantCity", "AUSTIN");
        addPayload.put("merchantZip", "78701");
        addPayload.put("confirm", "Y");

        mockMvc.perform(post("/api/transactions")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(addPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Transaction added successfully")));

        assertThat(transactionRepository.count()).isEqualTo(countBefore + 1);

        // Transaction Report request (CORPT00)
        mockMvc.perform(post("/api/reports/transactions")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "monthly", "Y",
                                "confirm", "Y"
                        ))))
                .andExpect(status().isAccepted());

        // Verify UI pages render cleanly
        mockMvc.perform(get("/ui/cotrn00").session(userSession)).andExpect(status().isOk());
        mockMvc.perform(get("/ui/cotrn01").session(userSession)).andExpect(status().isOk());
        mockMvc.perform(get("/ui/cotrn02").session(userSession)).andExpect(status().isOk());
        mockMvc.perform(get("/ui/corpt00").session(userSession)).andExpect(status().isOk());
    }

    @Test
    @Order(6)
    void billPayFlowEndToEnd() throws Exception {
        MockHttpSession userSession = signon(regularUserId, regularPassword);
        String acctIdStr = formatAcctId(billPayAccount.getAcctId());
        long tranCountBefore = transactionRepository.count();

        // Lookup account balance on COBIL00
        mockMvc.perform(get("/api/billpay/{acctId}", acctIdStr).session(userSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/cobil00").session(userSession)).andExpect(status().isOk());

        // Confirm payment (Y) -> zeroes account balance and inserts a Bill Payment transaction
        mockMvc.perform(post("/api/billpay")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("acctId", acctIdStr, "confirm", "Y"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Payment successful")));

        AccountEntity paidAccount = accountRepository.findById(billPayAccount.getAcctId()).orElseThrow();
        assertThat(paidAccount.getCurrBal()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(transactionRepository.count()).isEqualTo(tranCountBefore + 1);
    }

    @Test
    @Order(7)
    void optionalAuthTranTypeAndMqFlowsEndToEnd() throws Exception {
        MockHttpSession userSession = signon(regularUserId, regularPassword);
        MockHttpSession adminSession = signon(adminUserId, adminPassword);

        // 1. IMS Pending Authorization Summary, Detail, Decision, and Fraud Toggle
        List<PendingAuthDetailEntity> existingAuths = pendingAuthDetailRepository.findAll();
        assertThat(existingAuths).isNotEmpty();
        PendingAuthDetailEntity sampleAuth = existingAuths.getFirst();

        mockMvc.perform(get("/api/authorizations/summary/{acctId}", sampleAuth.getAcctId()).session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.rows").isArray());
        mockMvc.perform(get("/api/authorizations/detail/{acctId}/{date9c}/{time9c}",
                        sampleAuth.getAcctId(), sampleAuth.getAuthDate9c(), sampleAuth.getAuthTime9c())
                        .session(userSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/copau00").session(userSession)).andExpect(status().isOk());
        mockMvc.perform(get("/ui/copau01")
                        .param("acctId", String.valueOf(sampleAuth.getAcctId()))
                        .param("authDate9c", String.valueOf(sampleAuth.getAuthDate9c()))
                        .param("authTime9c", String.valueOf(sampleAuth.getAuthTime9c()))
                        .session(userSession))
                .andExpect(status().isOk());

        // Real-time authorization decision (COPAUA0C)
        Map<String, Object> authDecisionReq = new LinkedHashMap<>();
        authDecisionReq.put("authDate", "261214");
        authDecisionReq.put("authTime", "120000");
        authDecisionReq.put("cardNum", primaryCard.getCardNum().trim());
        authDecisionReq.put("authType", "P");
        authDecisionReq.put("cardExpiryDate", "2912");
        authDecisionReq.put("messageType", "0100");
        authDecisionReq.put("messageSource", "POS");
        authDecisionReq.put("processingCode", "000000");
        authDecisionReq.put("transactionAmt", new BigDecimal("15.00"));
        authDecisionReq.put("merchantCatgCode", "5411");
        authDecisionReq.put("acqrCountryCode", "840");
        authDecisionReq.put("posEntryMode", "05");
        authDecisionReq.put("merchantId", "MERCH001");
        authDecisionReq.put("merchantName", "E2E AUTH SHOP");
        authDecisionReq.put("merchantCity", "AUSTIN");
        authDecisionReq.put("merchantState", "TX");
        authDecisionReq.put("merchantZip", "78701");
        authDecisionReq.put("transactionId", "AUTH-E2E-001");

        mockMvc.perform(post("/api/authorizations/decide")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(authDecisionReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approved").isBoolean());

        // Fraud toggle (COPAUS2C)
        long fraudBefore = authFraudReportRepository.count();
        mockMvc.perform(post("/api/authorizations/detail/{acctId}/{date9c}/{time9c}/fraud",
                        sampleAuth.getAcctId(), sampleAuth.getAuthDate9c(), sampleAuth.getAuthTime9c())
                        .session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        assertThat(authFraudReportRepository.count()).isGreaterThanOrEqualTo(fraudBefore);

        // 2. DB2 Transaction Type & Category Maintenance (COTRTLIC / COTRTUPC)
        mockMvc.perform(get("/api/transaction-types").session(adminSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/ui/cotrtli").session(adminSession)).andExpect(status().isOk());

        mockMvc.perform(post("/api/transaction-types")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("tranType", "99", "tranTypeDesc", "E2E TEST TYPE"))))
                .andExpect(status().isCreated());
        assertThat(transactionTypeRepository.findById("99")).isPresent();

        mockMvc.perform(post("/api/transaction-types/99/categories")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("tranCatCd", 9901, "tranCatTypeDesc", "E2E TEST CAT"))))
                .andExpect(status().isCreated());

        mockMvc.perform(put("/api/transaction-types/99")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("tranType", "99", "tranTypeDesc", "E2E UPDATED TYPE"))))
                .andExpect(status().isOk());

        // Clean up test category & type
        mockMvc.perform(delete("/api/transaction-types/99/categories/9901").session(adminSession))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/transaction-types/99").session(adminSession))
                .andExpect(status().isOk());
        assertThat(transactionTypeRepository.findById("99")).isEmpty();

        // 3. MQ Request/Reply (CODATE01 & COACCT01)
        mockMvc.perform(post("/api/mq/date")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemDate").isNotEmpty());

        mockMvc.perform(post("/api/mq/account-lookup")
                        .session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("accountId", primaryAccount.getAcctId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found").value(true));
    }

    @Test
    @Order(8)
    void fullBatchCycleExecutesEndToEndAndVerifiesBalancesStatementsAndReports(@TempDir Path batchWorkDir) throws Exception {
        // Snapshot pre-batch DB state
        long preBatchTransactCount = transactionRepository.count();
        BigDecimal preDebitAcctBal = accountRepository.findById(batchDebitAccount.getAcctId())
                .orElseThrow().getCurrBal();
        BigDecimal preCreditAcctBal = accountRepository.findById(batchCreditAccount.getAcctId())
                .orElseThrow().getCurrBal();
        BigDecimal totalBalBefore = accountRepository.findAll().stream()
                .map(AccountEntity::getCurrBal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Prepare fresh daily transaction file: 2 valid records + 1 invalid card (for reject verification)
        TransactionEntity debitTx = buildDailyTran(
                "9999999999000001", "01", 1, "BATCH", "E2E BATCH DEBIT",
                new BigDecimal("100.00"), batchDebitCard.getCardNum().trim(), "2022-07-11-10.00.00.000000");
        TransactionEntity creditTx = buildDailyTran(
                "9999999999000002", "02", 2, "BATCH", "E2E BATCH CREDIT",
                new BigDecimal("-25.00"), batchCreditCard.getCardNum().trim(), "2022-07-11-10.05.00.000000");
        TransactionEntity invalidCardTx = buildDailyTran(
                "9999999999000003", "01", 1, "BATCH", "E2E INVALID CARD",
                new BigDecimal("50.00"), "9999999999999999", "2022-07-11-10.10.00.000000");

        Path dailyTranFile = batchWorkDir.resolve("dalytran.txt");
        Files.write(dailyTranFile, List.of(
                TransactionRecordCodec.formatAscii(debitTx),
                TransactionRecordCodec.formatAscii(creditTx),
                TransactionRecordCodec.formatAscii(invalidCardTx)
        ), StandardCharsets.UTF_8);

        Path backupFile = batchWorkDir.resolve("transact.bkp");
        Path combinedFile = batchWorkDir.resolve("transact.combined");
        Path rejectsFile = batchWorkDir.resolve("dalyrejs.out");
        Path intcalcOut = batchWorkDir.resolve("intcalc.transact");
        Path stmtTxt = batchWorkDir.resolve("statemnt.txt");
        Path stmtHtml = batchWorkDir.resolve("statemnt.html");
        Path stmtPdf = batchWorkDir.resolve("statemnt.pdf");
        Path reportFile = batchWorkDir.resolve("tranrept.txt");

        Map<String, String> params = new LinkedHashMap<>();
        params.put("backupFile", backupFile.toString());
        params.put("dailyTranFile", dailyTranFile.toString());
        params.put("combinedFile", combinedFile.toString());
        params.put("loadToDatabase", "false");
        params.put("rejectsFile", rejectsFile.toString());
        params.put("parmDate", "2022-07-11");
        params.put("transactOutputPath", intcalcOut.toString());
        params.put("textOutputPath", stmtTxt.toString());
        params.put("htmlOutputPath", stmtHtml.toString());
        params.put("pdfOutputPath", stmtPdf.toString());
        params.put("generatePdf", "true");
        params.put("startDate", "2020-01-01");
        params.put("endDate", "2026-12-31");
        params.put("reportFile", reportFile.toString());

        Map<String, Object> cycleRequest = Map.of(
                "businessDate", "2022-07-11",
                "parameters", params
        );

        // Execute full batch cycle: TRANBKP -> COMBTRAN -> POSTTRAN -> INTCALC -> CREASTMT -> TRANREPT
        MvcResult cycleResult = mockMvc.perform(post("/api/batch/full-cycle")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(cycleRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(FullBatchCycleService.STATUS_COMPLETED))
                .andExpect(jsonPath("$.steps.length()").value(6))
                .andExpect(jsonPath("$.steps[0].jobName").value("tranbkpJob"))
                .andExpect(jsonPath("$.steps[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.steps[1].jobName").value("combtranJob"))
                .andExpect(jsonPath("$.steps[1].status").value("COMPLETED"))
                .andExpect(jsonPath("$.steps[2].jobName").value("posttranJob"))
                .andExpect(jsonPath("$.steps[2].status").value("COMPLETED"))
                .andExpect(jsonPath("$.steps[3].jobName").value("intcalcJob"))
                .andExpect(jsonPath("$.steps[3].status").value("COMPLETED"))
                .andExpect(jsonPath("$.steps[4].jobName").value("creastmtJob"))
                .andExpect(jsonPath("$.steps[4].status").value("COMPLETED"))
                .andExpect(jsonPath("$.steps[5].jobName").value("tranreptJob"))
                .andExpect(jsonPath("$.steps[5].status").value("COMPLETED"))
                .andReturn();

        JsonNode cycleJson = objectMapper.readTree(cycleResult.getResponse().getContentAsString());

        // 1. Verify TRANBKP output
        assertThat(backupFile).exists();
        assertThat(Files.readAllLines(backupFile, StandardCharsets.UTF_8).size())
                .isGreaterThanOrEqualTo((int) preBatchTransactCount);

        // 2. Verify COMBTRAN output
        assertThat(combinedFile).exists();
        assertThat(Files.size(combinedFile)).isGreaterThan(0);

        // 3. Verify POSTTRAN metrics, rejects file, and posted rows
        JsonNode posttranMetrics = cycleJson.path("steps").get(2).path("metrics");
        assertThat(posttranMetrics.path("processedCount").asInt()).isEqualTo(3);
        assertThat(posttranMetrics.path("postedCount").asInt()).isEqualTo(2);
        assertThat(posttranMetrics.path("rejectedCount").asInt()).isEqualTo(1);
        assertThat(rejectsFile).exists();
        assertThat(Files.readString(rejectsFile, StandardCharsets.UTF_8))
                .contains("9999999999999999");
        assertThat(transactionRepository.findById("9999999999000001")).isPresent();
        assertThat(transactionRepository.findById("9999999999000002")).isPresent();
        assertThat(transactionRepository.findById("9999999999000003")).isEmpty();

        // 4. Verify INTCALC metrics and final DB balances
        JsonNode intcalcMetrics = cycleJson.path("steps").get(3).path("metrics");
        int accountsUpdatedByInt = intcalcMetrics.path("accountsUpdated").asInt();
        int interestTxPosted = intcalcMetrics.path("transactionsPosted").asInt();
        assertThat(accountsUpdatedByInt).isGreaterThan(0);
        assertThat(interestTxPosted).isGreaterThan(0);
        assertThat(intcalcOut).exists();

        // Final balances: debit account increased by at least +100.00 (plus interest if any),
        // credit account changed by -25.00 + any interest, and cycle credit/debit reset to 0.00
        AccountEntity finalDebitAcct = accountRepository.findById(batchDebitAccount.getAcctId()).orElseThrow();
        AccountEntity finalCreditAcct = accountRepository.findById(batchCreditAccount.getAcctId()).orElseThrow();
        assertThat(finalDebitAcct.getCurrBal()).isGreaterThanOrEqualTo(preDebitAcctBal.add(new BigDecimal("100.00")));
        assertThat(finalCreditAcct.getCurrBal()).isGreaterThanOrEqualTo(preCreditAcctBal.subtract(new BigDecimal("25.00")));
        assertThat(finalDebitAcct.getCurrCycCredit()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(finalDebitAcct.getCurrCycDebit()).isEqualByComparingTo(BigDecimal.ZERO);

        BigDecimal totalBalAfter = accountRepository.findAll().stream()
                .map(AccountEntity::getCurrBal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalBalAfter).isGreaterThan(totalBalBefore);
        assertThat(transactionRepository.count()).isEqualTo(preBatchTransactCount + 2 + interestTxPosted);
        assertThat(tcatbalRepository.count()).isGreaterThan(0);

        // 5. Verify CREASTMT text, HTML, and PDF statements
        JsonNode creastmtMetrics = cycleJson.path("steps").get(4).path("metrics");
        assertThat(creastmtMetrics.path("cardsProcessed").asInt()).isGreaterThan(0);
        assertThat(creastmtMetrics.path("transactionsPrinted").asInt()).isGreaterThan(0);
        assertThat(stmtTxt).exists();
        assertThat(stmtHtml).exists();
        assertThat(stmtPdf).exists();

        String txtContent = Files.readString(stmtTxt, StandardCharsets.UTF_8);
        String htmlContent = Files.readString(stmtHtml, StandardCharsets.UTF_8);
        byte[] pdfBytes = Files.readAllBytes(stmtPdf);
        assertThat(txtContent).contains("STATEMENT").contains("Basic Details");
        assertThat(htmlContent).containsIgnoringCase("<html");
        assertThat(new String(pdfBytes, 0, Math.min(5, pdfBytes.length), StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");

        // 6. Verify TRANREPT report
        JsonNode tranreptMetrics = cycleJson.path("steps").get(5).path("metrics");
        assertThat(tranreptMetrics.path("transactionCount").asInt()).isGreaterThan(0);
        assertThat(reportFile).exists();
        String reportContent = Files.readString(reportFile, StandardCharsets.UTF_8);
        assertThat(reportContent)
                .contains("DALYREPT")
                .contains("Daily Transaction Report")
                .contains("Grand Total");

        // 7. Verify GDG generation archive recorded
        mockMvc.perform(get("/api/batch/gdg/FULLBATCH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].generationId").value("G0001V00"));
    }

    private MockHttpSession signon(String userId, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/signon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userId", userId, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return session;
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private static String formatAcctId(Long acctId) {
        return String.format("%011d", acctId);
    }

    private static String trimOrDefault(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim();
    }

    private static TransactionEntity buildDailyTran(
            String tranId,
            String typeCd,
            int catCd,
            String source,
            String desc,
            BigDecimal amount,
            String cardNum,
            String timestamp) {
        TransactionEntity tx = new TransactionEntity();
        tx.setTranId(tranId);
        tx.setTranTypeCd(typeCd);
        tx.setTranCatCd(catCd);
        tx.setTranSource(source);
        tx.setTranDesc(desc);
        tx.setTranAmt(amount);
        tx.setTranMerchantId(100001L);
        tx.setTranMerchantName("E2E BATCH MERCHANT");
        tx.setTranMerchantCity("AUSTIN");
        tx.setTranMerchantZip("78701");
        tx.setTranCardNum(cardNum);
        tx.setTranOrigTs(timestamp);
        tx.setTranProcTs(timestamp);
        return tx;
    }
}
