package com.carddemo.online.transactions.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.DateValidationService;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.transactions.dto.TransactionReportRequest;
import com.carddemo.online.transactions.dto.TransactionReportSubmission;
import com.carddemo.online.transactions.dto.TransactionReportType;
import com.carddemo.online.transactions.event.TransactionReportRequestedEvent;
import com.carddemo.online.transactions.event.TransactionReportTrigger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionReportServiceTest {

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private ObjectProvider<TransactionReportTrigger> triggerProvider;

    @Mock
    private TransactionReportTrigger trigger;

    private TransactionReportService service;

    @BeforeEach
    void setUp() {
        CardDemoClock fixedClock = CardDemoClock.fixed(LocalDateTime.of(2024, 2, 15, 10, 30, 0), ZoneOffset.UTC);
        service = new TransactionReportService(fixedClock, new DateValidationService(), eventPublisher, triggerProvider);
    }

    @Test
    void monthlyReportCalculatesLeapYearMonthRangeAndDispatchesTriggerAndEvent() {
        when(triggerProvider.getIfAvailable()).thenReturn(trigger);
        when(trigger.triggerReport(any())).thenAnswer(inv -> inv.getArgument(0));

        TransactionReportRequest req = new TransactionReportRequest();
        req.setMonthly("X");
        req.setConfirm("Y");

        CardDemoCommarea commarea = new CardDemoCommarea();
        commarea.setUserId("USER0001");

        ScreenResponse response = service.submitReportRequest(req, commarea);

        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.SUCCESS);
        assertThat(response.getMessage()).isEqualTo("Monthly report submitted for printing ...");

        TransactionReportSubmission submission = (TransactionReportSubmission) response.getFields().get("submission");
        assertThat(submission.reportType()).isEqualTo(TransactionReportType.MONTHLY);
        assertThat(submission.startDate()).isEqualTo(LocalDate.of(2024, 2, 1));
        assertThat(submission.endDate()).isEqualTo(LocalDate.of(2024, 2, 29));
        assertThat(submission.requestedBy()).isEqualTo("USER0001");

        verify(trigger).triggerReport(submission);
        ArgumentCaptor<TransactionReportRequestedEvent> eventCaptor =
                ArgumentCaptor.forClass(TransactionReportRequestedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue().submission()).isEqualTo(submission);
    }

    @Test
    void yearlyReportCalculatesFullYearRangeAndWorksWithoutTriggerBean() {
        when(triggerProvider.getIfAvailable()).thenReturn(null);

        TransactionReportRequest req = new TransactionReportRequest();
        req.setYearly("Y");
        req.setConfirm("y");

        ScreenResponse response = service.submitReportRequest(req, new CardDemoCommarea());

        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.SUCCESS);
        assertThat(response.getMessage()).isEqualTo("Yearly report submitted for printing ...");

        TransactionReportSubmission submission = (TransactionReportSubmission) response.getFields().get("submission");
        assertThat(submission.startDate()).isEqualTo(LocalDate.of(2024, 1, 1));
        assertThat(submission.endDate()).isEqualTo(LocalDate.of(2024, 12, 31));
        verify(eventPublisher).publishEvent(any(TransactionReportRequestedEvent.class));
    }

    @Test
    void customReportValidatesDatesAndSubmitsWhenConfirmed() {
        when(triggerProvider.getIfAvailable()).thenReturn(null);

        TransactionReportRequest req = new TransactionReportRequest();
        req.setCustom("X");
        req.setStartMonth("1");
        req.setStartDay("5");
        req.setStartYear("2026");
        req.setEndMonth("03");
        req.setEndDay("31");
        req.setEndYear("2026");
        req.setConfirm("Y");

        ScreenResponse response = service.submitReportRequest(req, new CardDemoCommarea());

        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.SUCCESS);
        assertThat(response.getMessage()).isEqualTo("Custom report submitted for printing ...");

        TransactionReportSubmission submission = (TransactionReportSubmission) response.getFields().get("submission");
        assertThat(submission.startDate()).isEqualTo(LocalDate.of(2026, 1, 5));
        assertThat(submission.endDate()).isEqualTo(LocalDate.of(2026, 3, 31));
    }

    @Test
    void customReportRejectsEmptyAndInvalidDateComponents() {
        TransactionReportRequest noType = new TransactionReportRequest();
        assertThat(service.submitReportRequest(noType, new CardDemoCommarea()).getMessage())
                .isEqualTo(TransactionReportService.MSG_SELECT_REPORT_TYPE);

        TransactionReportRequest emptyStartMonth = new TransactionReportRequest();
        emptyStartMonth.setCustom("X");
        assertThat(service.submitReportRequest(emptyStartMonth, new CardDemoCommarea()).getMessage())
                .isEqualTo(TransactionReportService.MSG_START_MONTH_EMPTY);

        TransactionReportRequest badMonth = new TransactionReportRequest();
        badMonth.setCustom("X");
        badMonth.setStartMonth("13");
        badMonth.setStartDay("01");
        badMonth.setStartYear("2026");
        badMonth.setEndMonth("12");
        badMonth.setEndDay("31");
        badMonth.setEndYear("2026");
        assertThat(service.submitReportRequest(badMonth, new CardDemoCommarea()).getMessage())
                .isEqualTo(TransactionReportService.MSG_START_MONTH_INVALID);

        TransactionReportRequest badCalendarDate = new TransactionReportRequest();
        badCalendarDate.setCustom("X");
        badCalendarDate.setStartMonth("02");
        badCalendarDate.setStartDay("30");
        badCalendarDate.setStartYear("2026");
        badCalendarDate.setEndMonth("03");
        badCalendarDate.setEndDay("01");
        badCalendarDate.setEndYear("2026");
        assertThat(service.submitReportRequest(badCalendarDate, new CardDemoCommarea()).getMessage())
                .isEqualTo(TransactionReportService.MSG_START_DATE_INVALID);
    }

    @Test
    void confirmationPromptCancelAndInvalidConfirmBehavePerCobol() {
        TransactionReportRequest promptReq = new TransactionReportRequest();
        promptReq.setMonthly("X");
        ScreenResponse prompt = service.submitReportRequest(promptReq, new CardDemoCommarea());
        assertThat(prompt.getMessage()).isEqualTo("Please confirm to print the Monthly report...");
        verify(eventPublisher, never()).publishEvent(any());

        TransactionReportRequest cancelReq = new TransactionReportRequest();
        cancelReq.setMonthly("X");
        cancelReq.setConfirm("N");
        ScreenResponse canceled = service.submitReportRequest(cancelReq, new CardDemoCommarea());
        assertThat(canceled.getMessage()).isEmpty();
        verify(eventPublisher, never()).publishEvent(any());

        TransactionReportRequest invalidReq = new TransactionReportRequest();
        invalidReq.setMonthly("X");
        invalidReq.setConfirm("Q");
        ScreenResponse invalid = service.submitReportRequest(invalidReq, new CardDemoCommarea());
        assertThat(invalid.getMessageSeverity()).isEqualTo(MessageSeverity.ERROR);
        assertThat(invalid.getMessage()).isEqualTo("\"Q\" is not a valid value to confirm...");
    }

    @Test
    void triggerFailureReturnsTdqWriteErrorMessage() {
        when(triggerProvider.getIfAvailable()).thenReturn(trigger);
        when(trigger.triggerReport(any())).thenThrow(new IllegalStateException("Batch launcher down"));

        TransactionReportRequest req = new TransactionReportRequest();
        req.setMonthly("X");
        req.setConfirm("Y");

        ScreenResponse response = service.submitReportRequest(req, new CardDemoCommarea());
        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.ERROR);
        assertThat(response.getMessage()).isEqualTo(TransactionReportService.MSG_TDQ_WRITE_ERROR);
    }
}
