package com.carddemo.online.extensions;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.AuthFraudReportEntity;
import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionTypeEntity;
import com.carddemo.online.extensions.auth.AuthFraudService;
import com.carddemo.online.extensions.auth.AuthorizationDecisionService;
import com.carddemo.online.extensions.auth.AuthorizationRequest;
import com.carddemo.online.extensions.auth.AuthorizationResponse;
import com.carddemo.online.extensions.auth.AuthorizationRestController;
import com.carddemo.online.extensions.auth.AuthorizationUiController;
import com.carddemo.online.extensions.auth.PendingAuthQueryService;
import com.carddemo.online.extensions.mq.CardDemoMessage;
import com.carddemo.online.extensions.mq.CardDemoMessageTransport;
import com.carddemo.online.extensions.mq.MqAccountLookupService;
import com.carddemo.online.extensions.mq.MqDateService;
import com.carddemo.online.extensions.mq.MqRestController;
import com.carddemo.online.extensions.trantype.TransactionTypeRestController;
import com.carddemo.online.extensions.trantype.TransactionTypeService;
import com.carddemo.online.extensions.trantype.TransactionTypeUiController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        AuthorizationRestController.class,
        AuthorizationUiController.class,
        TransactionTypeRestController.class,
        TransactionTypeUiController.class,
        MqRestController.class
})
@ContextConfiguration(classes = CardDemoOnlineExtensionsTestApplication.class)
class OnlineExtensionsRestAndUiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthorizationDecisionService decisionService;
    @MockitoBean
    private PendingAuthQueryService queryService;
    @MockitoBean
    private AuthFraudService fraudService;
    @MockitoBean
    private TransactionTypeService transactionTypeService;
    @MockitoBean
    private MqAccountLookupService mqAccountLookupService;
    @MockitoBean
    private MqDateService mqDateService;
    @MockitoBean
    private CardDemoMessageTransport messageTransport;

    @Test
    void restAuthorizationDecideSummaryDetailAndFraud() throws Exception {
        when(decisionService.decide(any(AuthorizationRequest.class)))
                .thenReturn(new AuthorizationResponse("4000123456789012", "TXN1", "654321",
                        "00", "0000", new BigDecimal("50.00")));

        mockMvc.perform(post("/api/authorizations/decide")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "cardNum": "4000123456789012",
                                  "transactionAmt": 50.00,
                                  "transactionId": "TXN1"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authRespCode").value("00"))
                .andExpect(jsonPath("$.authIdCode").value("654321"));

        ScreenResponse summaryResp = ScreenResponse.builder("COPAU00")
                .message("Enter S to View Authorization Details")
                .messageSeverity(MessageSeverity.INFO)
                .commarea(new CardDemoCommarea())
                .fields(sampleCopau00Fields())
                .build();
        when(queryService.getSummaryScreen(eq(10000000001L), eq(0), any(CardDemoCommarea.class)))
                .thenReturn(summaryResp);

        mockMvc.perform(get("/api/authorizations/summary/10000000001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COPAU00"))
                .andExpect(jsonPath("$.fields.acctId").value("10000000001"));

        ScreenResponse detailResp = ScreenResponse.builder("COPAU01")
                .messageSeverity(MessageSeverity.INFO)
                .commarea(new CardDemoCommarea())
                .fields(sampleCopau01Fields())
                .build();
        when(queryService.getDetailScreen(eq(10000000001L), eq(74000), eq(800000001), any(CardDemoCommarea.class)))
                .thenReturn(detailResp);

        mockMvc.perform(get("/api/authorizations/detail/10000000001/74000/800000001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COPAU01"))
                .andExpect(jsonPath("$.fields.merchantName").value("ACME GROCERY"));

        AuthFraudReportEntity fraudEntity = new AuthFraudReportEntity();
        fraudEntity.setCardNum("4000123456789012");
        fraudEntity.setAuthFraud("F");
        when(fraudService.toggleFraud(10000000001L, 74000, 800000001))
                .thenReturn(new AuthFraudService.FraudToggleResult(true, "F", "ADD SUCCESS",
                        "Authorization marked as Fraud (ADD SUCCESS)", fraudEntity));

        mockMvc.perform(post("/api/authorizations/detail/10000000001/74000/800000001/fraud"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fraudStatus").value("F"))
                .andExpect(jsonPath("$.operation").value("ADD SUCCESS"));
    }

    @Test
    void restTransactionTypesCrudAndCategories() throws Exception {
        ScreenResponse listResp = ScreenResponse.builder("COTRTLI")
                .message("Type U to update, D to delete any record")
                .messageSeverity(MessageSeverity.INFO)
                .commarea(new CardDemoCommarea())
                .fields(sampleCotrtliFields())
                .build();
        when(transactionTypeService.listScreen(any(), any(), anyInt(), any())).thenReturn(listResp);

        mockMvc.perform(get("/api/transaction-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COTRTLI"))
                .andExpect(jsonPath("$.fields.rows[0].tranType").value("01"));

        TransactionTypeEntity entity = new TransactionTypeEntity();
        entity.setTranType("09");
        entity.setTranTypeDesc("Cash Advance");
        when(transactionTypeService.create("09", "Cash Advance"))
                .thenReturn(new TransactionTypeService.OperationResult(true, "CREATED", "Added", entity));

        mockMvc.perform(post("/api/transaction-types")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tranType\":\"09\",\"tranTypeDesc\":\"Cash Advance\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("CREATED"));

        when(transactionTypeService.update("09", "ATM Cash"))
                .thenReturn(new TransactionTypeService.OperationResult(true, "UPDATED", "Updated", entity));

        mockMvc.perform(put("/api/transaction-types/09")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tranTypeDesc\":\"ATM Cash\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("UPDATED"));

        when(transactionTypeService.delete("09"))
                .thenReturn(new TransactionTypeService.OperationResult(true, "DELETED", "Deleted", entity));

        mockMvc.perform(delete("/api/transaction-types/09"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("DELETED"));

        TransactionCategoryEntity cat = new TransactionCategoryEntity();
        cat.setTranType("01");
        cat.setTranCatCd(1001);
        cat.setTranCatTypeDesc("Grocery");
        when(transactionTypeService.listCategories("01")).thenReturn(List.of(cat));

        mockMvc.perform(get("/api/transaction-types/01/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tranCatCd").value(1001));
    }

    @Test
    void restMqAccountLookupDateAndQueueOperations() throws Exception {
        CardDemoMessage acctReply = new CardDemoMessage(
                CardDemoMessageTransport.QUEUE_ACCT_REPLY, "", "CORR-1", "MSG-1",
                "ACCOUNT ID : 10000000001ACCOUNT STATUS : Y");
        when(mqAccountLookupService.requestReply("INQA10000000001")).thenReturn(acctReply);
        when(mqAccountLookupService.evaluate("INQA10000000001"))
                .thenReturn(new MqAccountLookupService.AccountLookupResult(
                        true, "INQA", 10000000001L, acctReply.payload(), null));

        mockMvc.perform(post("/api/mq/account-lookup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"function\":\"INQA\",\"accountId\":10000000001}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found").value(true))
                .andExpect(jsonPath("$.replyPayload").value(containsString("ACCOUNT ID : 10000000001")));

        CardDemoMessage dateReply = new CardDemoMessage(
                CardDemoMessageTransport.QUEUE_DATE_REPLY, "", "CORR-2", "MSG-2",
                "SYSTEM DATE : 06-15-2025SYSTEM TIME : 09:05:03");
        when(mqDateService.requestReply(anyString())).thenReturn(dateReply);
        when(mqDateService.evaluate())
                .thenReturn(new MqDateService.DateReplyResult("06-15-2025", "09:05:03", dateReply.payload()));

        mockMvc.perform(post("/api/mq/date")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemDate").value("06-15-2025"))
                .andExpect(jsonPath("$.replyPayload").value("SYSTEM DATE : 06-15-2025SYSTEM TIME : 09:05:03"));

        when(messageTransport.depth("CARD.DEMO.REQ.ACCT")).thenReturn(2);
        mockMvc.perform(get("/api/mq/queues/CARD.DEMO.REQ.ACCT/depth"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depth").value(2));

        when(messageTransport.receive("CARD.DEMO.REQ.ACCT")).thenReturn(Optional.of(acctReply));
        mockMvc.perform(post("/api/mq/queues/CARD.DEMO.REQ.ACCT/receive"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correlationId").value("CORR-1"));
    }

    @Test
    void uiViewsRenderAllFourThymeleafScreens() throws Exception {
        when(queryService.getSummaryScreen(anyLong(), anyInt(), any()))
                .thenReturn(ScreenResponse.builder("COPAU00")
                        .message("Enter S to View Authorization Details")
                        .messageSeverity(MessageSeverity.INFO)
                        .commarea(new CardDemoCommarea())
                        .fields(sampleCopau00Fields())
                        .build());
        mockMvc.perform(get("/ui/copau00").param("acctId", "10000000001"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("PENDING AUTHORIZATION SUMMARY (COPAU00)")))
                .andExpect(content().string(containsString("ACME GROCERY")));

        when(queryService.getDetailScreen(anyLong(), anyInt(), anyInt(), any()))
                .thenReturn(ScreenResponse.builder("COPAU01")
                        .messageSeverity(MessageSeverity.INFO)
                        .commarea(new CardDemoCommarea())
                        .fields(sampleCopau01Fields())
                        .build());
        mockMvc.perform(get("/ui/copau01")
                        .param("acctId", "10000000001")
                        .param("authDate9c", "74000")
                        .param("authTime9c", "800000001"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("PENDING AUTHORIZATION DETAIL (COPAU01)")))
                .andExpect(content().string(containsString("F5=Mark/Remove Fraud")));

        when(transactionTypeService.listScreen(any(), any(), anyInt(), any()))
                .thenReturn(ScreenResponse.builder("COTRTLI")
                        .message("Type U to update, D to delete any record")
                        .messageSeverity(MessageSeverity.INFO)
                        .commarea(new CardDemoCommarea())
                        .fields(sampleCotrtliFields())
                        .build());
        mockMvc.perform(get("/ui/cotrtli"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("LIST TRANSACTION TYPES (COTRTLI)")))
                .andExpect(content().string(containsString("Purchase")));

        when(transactionTypeService.getMaintenanceScreen(any(), any()))
                .thenReturn(ScreenResponse.builder("COTRTUP")
                        .message("Modify description to update or press Delete")
                        .messageSeverity(MessageSeverity.INFO)
                        .commarea(new CardDemoCommarea())
                        .fields(sampleCotrtupFields())
                        .build());
        mockMvc.perform(get("/ui/cotrtup").param("tranType", "01"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("TRANSACTION TYPE MAINTENANCE (COTRTUP)")))
                .andExpect(content().string(containsString("Purchase")));
    }

    @Test
    void copau00RendersLookupFormWithoutAccountContext() throws Exception {
        Map<String, Object> emptyFields = new LinkedHashMap<>();
        emptyFields.put("tranId", "CPVS");
        emptyFields.put("progName", "COPAUS0C");
        emptyFields.put("curDate", "06/15/25");
        emptyFields.put("curTime", "10:15:00");
        emptyFields.put("rows", List.of());
        emptyFields.put("page", 0);
        emptyFields.put("totalPages", 0);
        emptyFields.put("hasPrevious", false);
        emptyFields.put("hasNext", false);

        when(queryService.getSummaryScreen(eq(null), eq(0), any(CardDemoCommarea.class)))
                .thenReturn(ScreenResponse.builder("COPAU00")
                        .message("Please enter a valid Account ID")
                        .messageSeverity(MessageSeverity.ERROR)
                        .commarea(new CardDemoCommarea())
                        .fields(emptyFields)
                        .build());

        mockMvc.perform(get("/ui/copau00"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("PENDING AUTHORIZATION SUMMARY (COPAU00)")))
                .andExpect(content().string(containsString("id=\"acctId\"")))
                .andExpect(content().string(containsString("ENTER=Lookup")))
                .andExpect(content().string(containsString("Please enter a valid Account ID")))
                .andExpect(content().string(containsString("No pending authorizations to display.")));
    }

    private static Map<String, Object> sampleCopau00Fields() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tranId", "CPVS");
        fields.put("progName", "COPAUS0C");
        fields.put("curDate", "06/15/25");
        fields.put("curTime", "10:15:00");
        fields.put("acctId", "10000000001");
        fields.put("custId", "100000001");
        fields.put("custName", "Alice Smith");
        fields.put("acctStatus", "Y");
        fields.put("ficoScore", "760");
        fields.put("creditLimit", "5000.00");
        fields.put("creditBalance", "200.00");
        fields.put("cashLimit", "1000.00");
        fields.put("cashBalance", "0.00");
        fields.put("approvedAuthCnt", 1);
        fields.put("approvedAuthAmt", "100.00");
        fields.put("declinedAuthCnt", 0);
        fields.put("declinedAuthAmt", "0.00");
        fields.put("page", 0);
        fields.put("totalPages", 1);
        fields.put("hasPrevious", false);
        fields.put("hasNext", false);
        fields.put("rows", List.of(Map.ofEntries(
                Map.entry("acctId", 10000000001L),
                Map.entry("authDate9c", 74000),
                Map.entry("authTime9c", 800000001),
                Map.entry("authDate", "06/15/25"),
                Map.entry("authTime", "14:30:45"),
                Map.entry("cardNum", "4000123456789012"),
                Map.entry("authType", "AUTH"),
                Map.entry("response", "APPROVED"),
                Map.entry("matchStatus", "PENDING"),
                Map.entry("transactionAmt", "100.00"),
                Map.entry("merchantName", "ACME GROCERY"),
                Map.entry("authFraud", "NONE")
        )));
        return fields;
    }

    private static Map<String, Object> sampleCopau01Fields() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tranId", "CPVD");
        fields.put("progName", "COPAUS1C");
        fields.put("curDate", "06/15/25");
        fields.put("curTime", "10:15:00");
        fields.put("acctId", "10000000001");
        fields.put("authDate9c", 74000);
        fields.put("authTime9c", 800000001);
        fields.put("cardNum", "4000123456789012");
        fields.put("authDate", "06/15/25");
        fields.put("authTime", "14:30:45");
        fields.put("authRespLabel", "APPROVED");
        fields.put("authRespCode", "00");
        fields.put("authReason", "0000-APPROVED");
        fields.put("authIdCode", "123456");
        fields.put("transactionAmt", "100.00");
        fields.put("approvedAmt", "100.00");
        fields.put("posEntryMode", "05");
        fields.put("messageSource", "VISA");
        fields.put("merchantCatgCode", "5411");
        fields.put("cardExpiryDate", "12/28");
        fields.put("authType", "AUTH");
        fields.put("transactionId", "TXN001");
        fields.put("matchStatus", "PENDING");
        fields.put("authFraud", "NONE");
        fields.put("merchantId", "MERCH1");
        fields.put("merchantName", "ACME GROCERY");
        fields.put("merchantCity", "AUSTIN");
        fields.put("merchantState", "TX");
        fields.put("merchantZip", "78701");
        return fields;
    }

    private static Map<String, Object> sampleCotrtliFields() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tranId", "CTLI");
        fields.put("progName", "COTRTLIC");
        fields.put("curDate", "06/15/25");
        fields.put("curTime", "10:15:00");
        fields.put("typeFilter", "");
        fields.put("descFilter", "");
        fields.put("page", 0);
        fields.put("totalPages", 1);
        fields.put("hasPrevious", false);
        fields.put("hasNext", false);
        fields.put("rows", List.of(Map.of(
                "tranType", "01",
                "tranTypeDesc", "Purchase",
                "categoryCount", 2
        )));
        return fields;
    }

    private static Map<String, Object> sampleCotrtupFields() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("tranId", "CTTU");
        fields.put("progName", "COTRTUPC");
        fields.put("curDate", "06/15/25");
        fields.put("curTime", "10:15:00");
        fields.put("tranType", "01");
        fields.put("tranTypeDesc", "Purchase");
        fields.put("categories", List.of());
        fields.put("exists", true);
        return fields;
    }
}
