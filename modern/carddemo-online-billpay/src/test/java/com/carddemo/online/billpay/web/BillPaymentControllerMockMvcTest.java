package com.carddemo.online.billpay.web;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoMessages;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenFieldError;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.billpay.BillPaymentConstants;
import com.carddemo.online.billpay.dto.BillPaymentResult;
import com.carddemo.online.billpay.dto.BillPaymentResult.Outcome;
import com.carddemo.online.billpay.service.BillPaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(controllers = {BillPaymentRestController.class, BillPaymentWebController.class})
@ContextConfiguration(classes = {
        BillPaymentControllerMockMvcTest.WebTestConfig.class,
        BillPaymentRestController.class,
        BillPaymentWebController.class
})
class BillPaymentControllerMockMvcTest {

    @Configuration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class
    })
    static class WebTestConfig {
        @Bean
        CardDemoClock cardDemoClock() {
            return CardDemoClock.fixed(LocalDateTime.of(2026, 12, 14, 10, 20, 30), ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardDemoClock clock;

    @MockitoBean
    private BillPaymentService billPaymentService;

    @BeforeEach
    void wireScreenResponseMapper() {
        BillPaymentService helper = new BillPaymentService(null, null, null, clock);
        when(billPaymentService.toScreenResponse(any(BillPaymentResult.class), any()))
                .thenAnswer(inv -> helper.toScreenResponse(inv.getArgument(0), inv.getArgument(1)));
    }

    @Test
    void restGetLookupReturnsBalanceAndConfirmPrompt() throws Exception {
        BillPaymentResult result = new BillPaymentResult(
                Outcome.CONFIRMATION_REQUIRED,
                "00000000001",
                new BigDecimal("199.95"),
                "+0000000199.95",
                "",
                null,
                null,
                BillPaymentConstants.MSG_CONFIRM_PAYMENT,
                MessageSeverity.INFO,
                false,
                false,
                true,
                BillPaymentConstants.FIELD_CONFIRM,
                List.of());
        when(billPaymentService.lookupAccount("00000000001")).thenReturn(result);

        mockMvc.perform(get("/api/billpay/00000000001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextScreen").value("COBIL00C"))
                .andExpect(jsonPath("$.message").value("Confirm to make a bill payment..."))
                .andExpect(jsonPath("$.messageSeverity").value("INFO"))
                .andExpect(jsonPath("$.fields.acctId").value("00000000001"))
                .andExpect(jsonPath("$.fields.currentBalance").value(199.95))
                .andExpect(jsonPath("$.fields.formattedBalance").value("+0000000199.95"))
                .andExpect(jsonPath("$.fields.requiresConfirmation").value(true));
    }

    @Test
    void restGetLookupZeroBalanceReturnsNothingToPay() throws Exception {
        BillPaymentResult result = new BillPaymentResult(
                Outcome.NOTHING_TO_PAY,
                "00000000002",
                new BigDecimal("0.00"),
                "+0000000000.00",
                "",
                null,
                null,
                BillPaymentConstants.MSG_NOTHING_TO_PAY,
                MessageSeverity.ERROR,
                false,
                false,
                false,
                BillPaymentConstants.FIELD_ACCT_ID,
                List.of(new ScreenFieldError("acctId", BillPaymentConstants.MSG_NOTHING_TO_PAY, "NOTHING_TO_PAY")));
        when(billPaymentService.lookupAccount("00000000002")).thenReturn(result);

        mockMvc.perform(get("/api/billpay/00000000002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("You have nothing to pay..."))
                .andExpect(jsonPath("$.messageSeverity").value("ERROR"))
                .andExpect(jsonPath("$.fields.currentBalance").value(0.00));
    }

    @Test
    void restGetLookupUnknownAccountReturns404() throws Exception {
        BillPaymentResult result = new BillPaymentResult(
                Outcome.NOT_FOUND,
                "00000000999",
                null,
                "",
                "",
                null,
                null,
                BillPaymentConstants.MSG_ACCT_NOT_FOUND,
                MessageSeverity.ERROR,
                false,
                false,
                false,
                BillPaymentConstants.FIELD_ACCT_ID,
                List.of(new ScreenFieldError("acctId", BillPaymentConstants.MSG_ACCT_NOT_FOUND, "ACCT_NOT_FOUND")));
        when(billPaymentService.lookupAccount("00000000999")).thenReturn(result);

        mockMvc.perform(get("/api/billpay/00000000999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account ID NOT found..."));
    }

    @Test
    void restPostConfirmPaymentReturnsSuccessAndTransactionId() throws Exception {
        BillPaymentResult result = new BillPaymentResult(
                Outcome.PAYMENT_SUCCESS,
                "",
                null,
                "",
                "",
                "0000000000000042",
                new BigDecimal("199.95"),
                BillPaymentConstants.paymentSuccessMessage("0000000000000042"),
                MessageSeverity.SUCCESS,
                true,
                true,
                false,
                BillPaymentConstants.FIELD_ACCT_ID,
                List.of());
        when(billPaymentService.processBillPayment("00000000001", "Y")).thenReturn(result);

        mockMvc.perform(post("/api/billpay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"acctId\":\"00000000001\",\"confirm\":\"Y\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Payment successful. Your Transaction ID is 0000000000000042."))
                .andExpect(jsonPath("$.messageSeverity").value("SUCCESS"))
                .andExpect(jsonPath("$.fields.transactionId").value("0000000000000042"))
                .andExpect(jsonPath("$.fields.paymentCompleted").value(true));
    }

    @Test
    void restPostInvalidConfirmReturns400() throws Exception {
        BillPaymentResult result = new BillPaymentResult(
                Outcome.VALIDATION_ERROR,
                "00000000001",
                null,
                "",
                "Z",
                null,
                null,
                BillPaymentConstants.MSG_INVALID_CONFIRM,
                MessageSeverity.ERROR,
                false,
                false,
                false,
                BillPaymentConstants.FIELD_CONFIRM,
                List.of(new ScreenFieldError("confirm", BillPaymentConstants.MSG_INVALID_CONFIRM, "CONFIRM_INVALID")));
        when(billPaymentService.processBillPayment("00000000001", "Z")).thenReturn(result);

        mockMvc.perform(post("/api/billpay/pay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"acctId\":\"00000000001\",\"confirm\":\"Z\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value. Valid values are (Y/N)..."))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("confirm"));
    }

    @Test
    void restPostClearReturnsClearedScreen() throws Exception {
        BillPaymentResult cleared = new BillPaymentResult(
                Outcome.CLEARED, "", null, "", "", null, null, "", MessageSeverity.INFO,
                true, false, false, BillPaymentConstants.FIELD_ACCT_ID, List.of());
        when(billPaymentService.clearScreen()).thenReturn(cleared);

        mockMvc.perform(post("/api/billpay/clear"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.cleared").value(true))
                .andExpect(jsonPath("$.fields.acctId").value(""));
    }

    @Test
    void uiGetRendersBmsScreenLayout() throws Exception {
        BillPaymentResult cleared = new BillPaymentResult(
                Outcome.CLEARED, "", null, "", "", null, null, "", MessageSeverity.INFO,
                true, false, false, BillPaymentConstants.FIELD_ACCT_ID, List.of());
        when(billPaymentService.clearScreen()).thenReturn(cleared);

        mockMvc.perform(get("/ui/cobil00"))
                .andExpect(status().isOk())
                .andExpect(view().name("billpay/cobil00"))
                .andExpect(content().string(containsString("CB00")))
                .andExpect(content().string(containsString("COBIL00C")))
                .andExpect(content().string(containsString("Bill Payment")))
                .andExpect(content().string(containsString("Enter Acct ID:")))
                .andExpect(content().string(containsString("12/14/26")))
                .andExpect(content().string(containsString("10:20:30")));
    }

    @Test
    void uiPostEnterWithHtmxReturnsFragmentWithSuccessMessage() throws Exception {
        BillPaymentResult result = new BillPaymentResult(
                Outcome.PAYMENT_SUCCESS, "", null, "", "", "0000000000000099", new BigDecimal("75.00"),
                BillPaymentConstants.paymentSuccessMessage("0000000000000099"),
                MessageSeverity.SUCCESS, true, true, false, BillPaymentConstants.FIELD_ACCT_ID, List.of());
        when(billPaymentService.processBillPayment("00000000001", "Y")).thenReturn(result);

        mockMvc.perform(post("/ui/cobil00")
                        .header("HX-Request", "true")
                        .param("acctId", "00000000001")
                        .param("confirm", "Y")
                        .param("action", "ENTER"))
                .andExpect(status().isOk())
                .andExpect(view().name("billpay/cobil00 :: billpay-screen"))
                .andExpect(content().string(containsString("Payment successful. Your Transaction ID is 0000000000000099.")));
    }

    @Test
    void uiPostPf3RedirectsToMainMenuOrPreviousProgram() throws Exception {
        MockHttpSession session = new MockHttpSession();
        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setFromProgram("COMEN01C");
        session.setAttribute(CardDemoCommarea.SESSION_ATTRIBUTE_KEY, commarea);

        mockMvc.perform(post("/ui/cobil00")
                        .session(session)
                        .param("action", "PF3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/comen01"));
    }

    @Test
    void uiPostPf4ClearsScreen() throws Exception {
        BillPaymentResult cleared = new BillPaymentResult(
                Outcome.CLEARED, "", null, "", "", null, null, "", MessageSeverity.INFO,
                true, false, false, BillPaymentConstants.FIELD_ACCT_ID, List.of());
        when(billPaymentService.clearScreen()).thenReturn(cleared);

        mockMvc.perform(post("/ui/cobil00")
                        .param("acctId", "00000000001")
                        .param("action", "PF4"))
                .andExpect(status().isOk())
                .andExpect(view().name("billpay/cobil00"));
    }

    @Test
    void uiPostInvalidActionShowsInvalidKeyMessage() throws Exception {
        mockMvc.perform(post("/ui/cobil00")
                        .param("action", "PF9"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(CardDemoMessages.MSG_INVALID_KEY)));
    }
}
