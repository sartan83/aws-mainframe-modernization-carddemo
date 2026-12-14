package com.carddemo.online.transactions.web;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.PagingResult;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.transactions.TransactionsTestApplication;
import com.carddemo.online.transactions.dto.TransactionDetailDto;
import com.carddemo.online.transactions.dto.TransactionListRow;
import com.carddemo.online.transactions.dto.TransactionReportSubmission;
import com.carddemo.online.transactions.dto.TransactionReportType;
import com.carddemo.online.transactions.service.TransactionAddService;
import com.carddemo.online.transactions.service.TransactionListService;
import com.carddemo.online.transactions.service.TransactionReportService;
import com.carddemo.online.transactions.service.TransactionViewService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TransactionRestController.class)
@ContextConfiguration(classes = TransactionsTestApplication.class)
class TransactionRestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TransactionListService listService;

    @MockitoBean
    private TransactionViewService viewService;

    @MockitoBean
    private TransactionAddService addService;

    @MockitoBean
    private TransactionReportService reportService;

    @Test
    void getTransactionsReturnsPagedRows() throws Exception {
        TransactionListRow row = new TransactionListRow(
                "0000000000000001", "07/15/26", "Coffee Shop", "Coffee Shop",
                new BigDecimal("12.50"), "+00000012.50");
        PagingResult<TransactionListRow> page = new PagingResult<>(
                List.of(row), 1, 10, 1L, false, false, "0000000000000001", "0000000000000001");
        ScreenResponse resp = ScreenResponse.builder("COTRN00C")
                .field("page", page)
                .commarea(new CardDemoCommarea())
                .build();

        when(listService.listTransactions(any(), any())).thenReturn(resp);

        mockMvc.perform(get("/api/transactions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COTRN00C"))
                .andExpect(jsonPath("$.fields.page.items[0].tranId").value("0000000000000001"))
                .andExpect(jsonPath("$.fields.page.items[0].formattedAmount").value("+00000012.50"));
    }

    @Test
    void getTransactionsForwardCallsPageForward() throws Exception {
        ScreenResponse resp = ScreenResponse.builder("COTRN00C")
                .message(TransactionListService.MSG_ALREADY_BOTTOM)
                .commarea(new CardDemoCommarea())
                .build();
        when(listService.pageForward(eq("0000000000000010"), anyInt(), anyBoolean(), any())).thenReturn(resp);

        mockMvc.perform(get("/api/transactions")
                        .param("direction", "FORWARD")
                        .param("lastTranId", "0000000000000010")
                        .param("page", "1")
                        .param("hasNext", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(TransactionListService.MSG_ALREADY_BOTTOM));
    }

    @Test
    void selectTransactionReturnsCotrn01cOnValidS() throws Exception {
        ScreenResponse resp = ScreenResponse.builder("COTRN01C")
                .field("selectedTranId", "0000000000000001")
                .commarea(new CardDemoCommarea())
                .build();
        when(listService.selectTransaction(eq("S"), eq("0000000000000001"), any())).thenReturn(resp);

        mockMvc.perform(post("/api/transactions/select")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selection\":\"S\",\"tranId\":\"0000000000000001\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COTRN01C"));
    }

    @Test
    void viewTransactionReturnsDetailAnd404WhenNotFound() throws Exception {
        TransactionDetailDto detail = new TransactionDetailDto(
                "0000000000000001", "4000123456789012", "01", 1001, "POS",
                new BigDecimal("12.50"), "+00000012.50", "Coffee Shop",
                "2026-07-15", "2026-07-16", 12345L, "Cafe", "NYC", "10001");
        when(viewService.viewTransaction(eq("0000000000000001"), any()))
                .thenReturn(ScreenResponse.builder("COTRN01C").field("transaction", detail).commarea(new CardDemoCommarea()).build());

        mockMvc.perform(get("/api/transactions/0000000000000001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.transaction.tranId").value("0000000000000001"))
                .andExpect(jsonPath("$.fields.transaction.formattedAmt").value("+00000012.50"));

        when(viewService.viewTransaction(eq("0000000000009999"), any()))
                .thenReturn(ScreenResponse.builder("COTRN01C")
                        .message(TransactionViewService.MSG_TRAN_NOT_FOUND)
                        .messageSeverity(MessageSeverity.ERROR)
                        .fieldError("tranId", TransactionViewService.MSG_TRAN_NOT_FOUND, "NOT_FOUND")
                        .commarea(new CardDemoCommarea())
                        .build());

        mockMvc.perform(get("/api/transactions/0000000000009999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(TransactionViewService.MSG_TRAN_NOT_FOUND));
    }

    @Test
    void postTransactionReturns201CreatedOnSuccess() throws Exception {
        ScreenResponse created = ScreenResponse.builder("COTRN02C")
                .message("Transaction added successfully.  Your Tran ID is 0000000000000100.")
                .messageSeverity(MessageSeverity.SUCCESS)
                .field("tranId", "0000000000000100")
                .commarea(new CardDemoCommarea())
                .build();
        when(addService.addTransaction(any(), any())).thenReturn(created);

        mockMvc.perform(post("/api/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"acctId\":\"12345678901\",\"confirm\":\"Y\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value("Transaction added successfully.  Your Tran ID is 0000000000000100."))
                .andExpect(jsonPath("$.fields.tranId").value("0000000000000100"));
    }

    @Test
    void postTransactionReportReturns202AcceptedOnSuccess() throws Exception {
        TransactionReportSubmission submission = new TransactionReportSubmission(
                "TRNRPT00-12345678", TransactionReportType.MONTHLY, "Monthly",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31),
                LocalDateTime.of(2026, 7, 15, 12, 0), "USER0001");
        ScreenResponse accepted = ScreenResponse.builder("CORPT00C")
                .message("Monthly report submitted for printing ...")
                .messageSeverity(MessageSeverity.SUCCESS)
                .field("submission", submission)
                .commarea(new CardDemoCommarea())
                .build();
        when(reportService.submitReportRequest(any(), any())).thenReturn(accepted);

        mockMvc.perform(post("/api/reports/transactions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"monthly\":\"X\",\"confirm\":\"Y\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value("Monthly report submitted for printing ..."))
                .andExpect(jsonPath("$.fields.submission.jobReferenceId").value("TRNRPT00-12345678"));
    }
}
