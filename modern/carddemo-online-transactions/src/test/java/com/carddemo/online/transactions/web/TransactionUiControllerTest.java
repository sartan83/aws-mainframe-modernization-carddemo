package com.carddemo.online.transactions.web;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.PagingResult;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.transactions.TransactionsTestApplication;
import com.carddemo.online.transactions.dto.TransactionAddRequest;
import com.carddemo.online.transactions.dto.TransactionDetailDto;
import com.carddemo.online.transactions.dto.TransactionListRow;
import com.carddemo.online.transactions.dto.TransactionReportRequest;
import com.carddemo.online.transactions.service.TransactionAddService;
import com.carddemo.online.transactions.service.TransactionListService;
import com.carddemo.online.transactions.service.TransactionReportService;
import com.carddemo.online.transactions.service.TransactionViewService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TransactionUiController.class)
@ContextConfiguration(classes = TransactionsTestApplication.class)
@Import(CardDemoClock.class)
class TransactionUiControllerTest {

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
    void cotrn00RendersTransactionListAndHandlesSSelectionRedirect() throws Exception {
        TransactionListRow row = new TransactionListRow(
                "0000000000000001", "07/15/26", "Coffee Shop", "Coffee Shop",
                new BigDecimal("12.50"), "+00000012.50");
        PagingResult<TransactionListRow> page = new PagingResult<>(
                List.of(row), 1, 10, 1L, false, false, "0000000000000001", "0000000000000001");
        when(listService.listTransactions(any(), any()))
                .thenReturn(ScreenResponse.builder("COTRN00C").field("page", page).commarea(new CardDemoCommarea()).build());

        mockMvc.perform(get("/ui/cotrn00"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("List Transactions")))
                .andExpect(content().string(containsString("0000000000000001")))
                .andExpect(content().string(containsString("+00000012.50")));

        when(listService.selectTransaction(eq("S"), eq("0000000000000001"), any()))
                .thenReturn(ScreenResponse.builder("COTRN01C")
                        .field("selectedTranId", "0000000000000001")
                        .commarea(new CardDemoCommarea())
                        .build());

        mockMvc.perform(post("/ui/cotrn00")
                        .param("action", "enter")
                        .param("sel", "S")
                        .param("rowTranId", "0000000000000001"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cotrn01?tranId=0000000000000001"));
    }

    @Test
    void cotrn01RendersTransactionDetailFromSessionCommarea() throws Exception {
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.putScreenData(TransactionListService.COMMAREA_SELECTED_TRAN_ID, "0000000000000042");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);

        TransactionDetailDto detail = new TransactionDetailDto(
                "0000000000000042", "4000123456789012", "01", 1001, "POS",
                new BigDecimal("99.95"), "+00000099.95", "Bookstore",
                "2026-07-15", "2026-07-16", 777L, "Powell Books", "Portland", "97209");
        when(viewService.viewTransaction(eq("0000000000000042"), any()))
                .thenReturn(ScreenResponse.builder("COTRN01C")
                        .field("searchTranId", "0000000000000042")
                        .field("transaction", detail)
                        .commarea(commarea)
                        .build());

        mockMvc.perform(get("/ui/cotrn01").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("View Transaction")))
                .andExpect(content().string(containsString("Powell Books")))
                .andExpect(content().string(containsString("+00000099.95")));
    }

    @Test
    void cotrn02RendersAddFormAndShowsSuccessMessageOnSubmit() throws Exception {
        when(addService.clearScreen(any()))
                .thenReturn(ScreenResponse.builder("COTRN02C")
                        .field("form", new TransactionAddRequest())
                        .commarea(new CardDemoCommarea())
                        .build());

        mockMvc.perform(get("/ui/cotrn02"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Add Transaction")));

        when(addService.addTransaction(any(), any()))
                .thenReturn(ScreenResponse.builder("COTRN02C")
                        .message("Transaction added successfully.  Your Tran ID is 0000000000000101.")
                        .messageSeverity(MessageSeverity.SUCCESS)
                        .field("form", new TransactionAddRequest())
                        .commarea(new CardDemoCommarea())
                        .build());

        mockMvc.perform(post("/ui/cotrn02")
                        .param("action", "enter")
                        .param("acctId", "12345678901")
                        .param("confirm", "Y"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Transaction added successfully")));
    }

    @Test
    void corpt00RendersReportScreenAndHandlesSubmitAndPf3() throws Exception {
        mockMvc.perform(get("/ui/corpt00"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Transaction Reports")))
                .andExpect(content().string(containsString("Monthly (Current Month)")));

        when(reportService.submitReportRequest(any(), any()))
                .thenReturn(ScreenResponse.builder("CORPT00C")
                        .message("Monthly report submitted for printing ...")
                        .messageSeverity(MessageSeverity.SUCCESS)
                        .field("form", new TransactionReportRequest())
                        .commarea(new CardDemoCommarea())
                        .build());

        mockMvc.perform(post("/ui/corpt00")
                        .param("action", "enter")
                        .param("monthly", "X")
                        .param("confirm", "Y"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Monthly report submitted for printing ...")));

        when(reportService.returnToMenu(any())).thenReturn(ScreenResponse.ok("COMEN01C", new CardDemoCommarea()));
        mockMvc.perform(post("/ui/corpt00").param("action", "pf3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/comen01"));
    }
}
