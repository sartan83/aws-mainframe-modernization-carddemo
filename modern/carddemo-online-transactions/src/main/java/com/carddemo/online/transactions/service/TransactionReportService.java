package com.carddemo.online.transactions.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.DateValidationService;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.online.transactions.dto.TransactionReportRequest;
import com.carddemo.online.transactions.dto.TransactionReportSubmission;
import com.carddemo.online.transactions.dto.TransactionReportType;
import com.carddemo.online.transactions.event.TransactionReportRequestedEvent;
import com.carddemo.online.transactions.event.TransactionReportTrigger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Spring service port of {@code CORPT00C.cbl} (Transaction Reports, CICS Tran {@code CR00}).
 * Replaces CICS extra-partition TDQ ({@code JOBS} / {@code INTRDR}) JCL submission with an
 * optional {@link TransactionReportTrigger} bean and a Spring {@link TransactionReportRequestedEvent},
 * keeping {@code carddemo-online-transactions} cleanly decoupled from batch modules.
 */
@Service
public class TransactionReportService {

    public static final String SCREEN_REPORT = "CORPT00C";
    public static final String SCREEN_MAIN_MENU = CardDemoConstants.PGM_MAIN_MENU;

    // Exact COBOL messages from CORPT00C.cbl
    public static final String MSG_SELECT_REPORT_TYPE = "Select a report type to print report...";
    public static final String MSG_START_MONTH_EMPTY = "Start Date - Month can NOT be empty...";
    public static final String MSG_START_DAY_EMPTY = "Start Date - Day can NOT be empty...";
    public static final String MSG_START_YEAR_EMPTY = "Start Date - Year can NOT be empty...";
    public static final String MSG_END_MONTH_EMPTY = "End Date - Month can NOT be empty...";
    public static final String MSG_END_DAY_EMPTY = "End Date - Day can NOT be empty...";
    public static final String MSG_END_YEAR_EMPTY = "End Date - Year can NOT be empty...";

    public static final String MSG_START_MONTH_INVALID = "Start Date - Not a valid Month...";
    public static final String MSG_START_DAY_INVALID = "Start Date - Not a valid Day...";
    public static final String MSG_START_YEAR_INVALID = "Start Date - Not a valid Year...";
    public static final String MSG_END_MONTH_INVALID = "End Date - Not a valid Month...";
    public static final String MSG_END_DAY_INVALID = "End Date - Not a valid Day...";
    public static final String MSG_END_YEAR_INVALID = "End Date - Not a valid Year...";

    public static final String MSG_START_DATE_INVALID = "Start Date - Not a valid date...";
    public static final String MSG_END_DATE_INVALID = "End Date - Not a valid date...";
    public static final String MSG_TDQ_WRITE_ERROR = "Unable to Write TDQ (JOBS)...";

    private final CardDemoClock clock;
    private final DateValidationService dateValidationService;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectProvider<TransactionReportTrigger> reportTriggerProvider;

    public TransactionReportService(
            CardDemoClock clock,
            DateValidationService dateValidationService,
            ApplicationEventPublisher eventPublisher,
            ObjectProvider<TransactionReportTrigger> reportTriggerProvider) {
        this.clock = clock;
        this.dateValidationService = dateValidationService;
        this.eventPublisher = eventPublisher;
        this.reportTriggerProvider = reportTriggerProvider;
    }

    /**
     * Validates and submits a Monthly, Yearly, or Custom transaction report request
     * ({@code PROCESS-ENTER-KEY} + {@code SUBMIT-JOB-TO-INTRDR} in {@code CORPT00C}).
     */
    public ScreenResponse submitReportRequest(TransactionReportRequest request, CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea != null ? commarea : new CardDemoCommarea();
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        TransactionReportRequest form = request != null ? copyRequest(request) : new TransactionReportRequest();
        TransactionReportType reportType = resolveReportType(form);

        if (reportType == null) {
            return errorResponse("reportType", MSG_SELECT_REPORT_TYPE, "REQUIRED", form, state);
        }

        LocalDate startDate;
        LocalDate endDate;

        switch (reportType) {
            case MONTHLY -> {
                LocalDate today = clock.today();
                startDate = today.withDayOfMonth(1);
                endDate = today.withDayOfMonth(today.lengthOfMonth());
            }
            case YEARLY -> {
                int year = clock.today().getYear();
                startDate = LocalDate.of(year, 1, 1);
                endDate = LocalDate.of(year, 12, 31);
            }
            case CUSTOM -> {
                CustomDateRangeResult customRange = validateCustomDateRange(form, state);
                if (customRange.errorResponse != null) {
                    return customRange.errorResponse;
                }
                startDate = customRange.startDate;
                endDate = customRange.endDate;
            }
            default -> {
                return errorResponse("reportType", MSG_SELECT_REPORT_TYPE, "REQUIRED", form, state);
            }
        }

        // Confirmation flow (SUBMIT-JOB-TO-INTRDR)
        String confirm = TransactionFormatting.trimToEmpty(form.getConfirm());
        if (confirm.isEmpty()) {
            String prompt = "Please confirm to print the " + reportType.displayName() + " report...";
            return ScreenResponse.builder(SCREEN_REPORT)
                    .message(prompt)
                    .messageSeverity(MessageSeverity.INFO)
                    .fieldError("confirm", prompt, "CONFIRM_REQUIRED")
                    .field("reportType", reportType)
                    .field("startDate", startDate.toString())
                    .field("endDate", endDate.toString())
                    .field("form", form)
                    .commarea(state)
                    .build();
        }

        if ("N".equalsIgnoreCase(confirm)) {
            return ScreenResponse.builder(SCREEN_REPORT)
                    .message("")
                    .messageSeverity(MessageSeverity.INFO)
                    .field("form", new TransactionReportRequest())
                    .commarea(state)
                    .build();
        }

        if (!"Y".equalsIgnoreCase(confirm)) {
            String invalidMsg = "\"" + confirm + "\" is not a valid value to confirm...";
            return errorResponse("confirm", invalidMsg, "INVALID_CONFIRM", form, state);
        }

        // Dispatch to optional batch trigger and publish Spring event
        TransactionReportSubmission submission = new TransactionReportSubmission(
                "TRNRPT00-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                reportType,
                reportType.displayName(),
                startDate,
                endDate,
                clock.now(),
                state.getUserId() != null ? state.getUserId() : "SYSTEM"
        );

        try {
            TransactionReportTrigger trigger = reportTriggerProvider.getIfAvailable();
            if (trigger != null) {
                TransactionReportSubmission triggered = trigger.triggerReport(submission);
                if (triggered != null) {
                    submission = triggered;
                }
            }
            eventPublisher.publishEvent(new TransactionReportRequestedEvent(submission));
        } catch (RuntimeException ex) {
            return errorResponse("reportType", MSG_TDQ_WRITE_ERROR, "TRIGGER_FAILED", form, state);
        }

        String successMessage = reportType.displayName() + " report submitted for printing ...";
        return ScreenResponse.builder(SCREEN_REPORT)
                .message(successMessage)
                .messageSeverity(MessageSeverity.SUCCESS)
                .field("submission", submission)
                .field("form", new TransactionReportRequest())
                .commarea(state)
                .build();
    }

    /**
     * PF3 — Return to Main Menu ({@code COMEN01C}).
     */
    public ScreenResponse returnToMenu(CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea != null ? commarea : new CardDemoCommarea();
        state.setFromTranId(CardDemoConstants.TRAN_TRAN_REPORT);
        state.setFromProgram(SCREEN_REPORT);
        state.setToTranId(CardDemoConstants.TRAN_MAIN_MENU);
        state.setToProgram(SCREEN_MAIN_MENU);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);
        return ScreenResponse.ok(SCREEN_MAIN_MENU, state);
    }

    private TransactionReportType resolveReportType(TransactionReportRequest form) {
        if (!TransactionFormatting.isBlank(form.getMonthly())) {
            return TransactionReportType.MONTHLY;
        }
        if (!TransactionFormatting.isBlank(form.getYearly())) {
            return TransactionReportType.YEARLY;
        }
        if (!TransactionFormatting.isBlank(form.getCustom())) {
            return TransactionReportType.CUSTOM;
        }
        return form.getReportType();
    }

    private CustomDateRangeResult validateCustomDateRange(TransactionReportRequest form, CardDemoCommarea state) {
        // Exact COBOL empty checks (CORPT00C lines 258-303)
        if (TransactionFormatting.isBlank(form.getStartMonth())) {
            return CustomDateRangeResult.error(errorResponse("startMonth", MSG_START_MONTH_EMPTY, "REQUIRED", form, state));
        }
        if (TransactionFormatting.isBlank(form.getStartDay())) {
            return CustomDateRangeResult.error(errorResponse("startDay", MSG_START_DAY_EMPTY, "REQUIRED", form, state));
        }
        if (TransactionFormatting.isBlank(form.getStartYear())) {
            return CustomDateRangeResult.error(errorResponse("startYear", MSG_START_YEAR_EMPTY, "REQUIRED", form, state));
        }
        if (TransactionFormatting.isBlank(form.getEndMonth())) {
            return CustomDateRangeResult.error(errorResponse("endMonth", MSG_END_MONTH_EMPTY, "REQUIRED", form, state));
        }
        if (TransactionFormatting.isBlank(form.getEndDay())) {
            return CustomDateRangeResult.error(errorResponse("endDay", MSG_END_DAY_EMPTY, "REQUIRED", form, state));
        }
        if (TransactionFormatting.isBlank(form.getEndYear())) {
            return CustomDateRangeResult.error(errorResponse("endYear", MSG_END_YEAR_EMPTY, "REQUIRED", form, state));
        }

        // Exact COBOL numeric & range checks (CORPT00C lines 329-379)
        String sMM = form.getStartMonth().trim();
        if (!TransactionFormatting.isAllDigits(sMM) || Integer.parseInt(sMM) < 1 || Integer.parseInt(sMM) > 12) {
            return CustomDateRangeResult.error(errorResponse("startMonth", MSG_START_MONTH_INVALID, "INVALID_MONTH", form, state));
        }
        String sDD = form.getStartDay().trim();
        if (!TransactionFormatting.isAllDigits(sDD) || Integer.parseInt(sDD) < 1 || Integer.parseInt(sDD) > 31) {
            return CustomDateRangeResult.error(errorResponse("startDay", MSG_START_DAY_INVALID, "INVALID_DAY", form, state));
        }
        String sYYYY = form.getStartYear().trim();
        if (!TransactionFormatting.isAllDigits(sYYYY)) {
            return CustomDateRangeResult.error(errorResponse("startYear", MSG_START_YEAR_INVALID, "INVALID_YEAR", form, state));
        }

        String eMM = form.getEndMonth().trim();
        if (!TransactionFormatting.isAllDigits(eMM) || Integer.parseInt(eMM) < 1 || Integer.parseInt(eMM) > 12) {
            return CustomDateRangeResult.error(errorResponse("endMonth", MSG_END_MONTH_INVALID, "INVALID_MONTH", form, state));
        }
        String eDD = form.getEndDay().trim();
        if (!TransactionFormatting.isAllDigits(eDD) || Integer.parseInt(eDD) < 1 || Integer.parseInt(eDD) > 31) {
            return CustomDateRangeResult.error(errorResponse("endDay", MSG_END_DAY_INVALID, "INVALID_DAY", form, state));
        }
        String eYYYY = form.getEndYear().trim();
        if (!TransactionFormatting.isAllDigits(eYYYY)) {
            return CustomDateRangeResult.error(errorResponse("endYear", MSG_END_YEAR_INVALID, "INVALID_YEAR", form, state));
        }

        // Normalize zero-padded MM / DD / YYYY as COBOL NUMVAL-C -> WS-NUM-99 / WS-NUM-9999 does
        String startMmPad = String.format("%02d", Integer.parseInt(sMM));
        String startDdPad = String.format("%02d", Integer.parseInt(sDD));
        String startYyyyPad = String.format("%04d", Integer.parseInt(sYYYY));
        String endMmPad = String.format("%02d", Integer.parseInt(eMM));
        String endDdPad = String.format("%02d", Integer.parseInt(eDD));
        String endYyyyPad = String.format("%04d", Integer.parseInt(eYYYY));

        form.setStartMonth(startMmPad);
        form.setStartDay(startDdPad);
        form.setStartYear(startYyyyPad);
        form.setEndMonth(endMmPad);
        form.setEndDay(endDdPad);
        form.setEndYear(endYyyyPad);

        String startDateStr = startYyyyPad + "-" + startMmPad + "-" + startDdPad;
        String endDateStr = endYyyyPad + "-" + endMmPad + "-" + endDdPad;

        DateValidationService.DateValidationResult startRes = dateValidationService.validateYyyyMmDd(startDateStr);
        if (!startRes.valid() && !startRes.isUnsupportedRange()) {
            return CustomDateRangeResult.error(errorResponse("startMonth", MSG_START_DATE_INVALID, "INVALID_DATE", form, state));
        }
        DateValidationService.DateValidationResult endRes = dateValidationService.validateYyyyMmDd(endDateStr);
        if (!endRes.valid() && !endRes.isUnsupportedRange()) {
            return CustomDateRangeResult.error(errorResponse("endMonth", MSG_END_DATE_INVALID, "INVALID_DATE", form, state));
        }

        LocalDate startDate = startRes.parsedDate() != null
                ? startRes.parsedDate()
                : LocalDate.of(Integer.parseInt(startYyyyPad), Integer.parseInt(startMmPad), Integer.parseInt(startDdPad));
        LocalDate endDate = endRes.parsedDate() != null
                ? endRes.parsedDate()
                : LocalDate.of(Integer.parseInt(endYyyyPad), Integer.parseInt(endMmPad), Integer.parseInt(endDdPad));

        return CustomDateRangeResult.ok(startDate, endDate);
    }

    private static ScreenResponse errorResponse(
            String field, String message, String code, TransactionReportRequest form, CardDemoCommarea state) {
        return ScreenResponse.builder(SCREEN_REPORT)
                .message(message)
                .messageSeverity(MessageSeverity.ERROR)
                .fieldError(field, message, code)
                .field("form", form)
                .commarea(state)
                .build();
    }

    private static TransactionReportRequest copyRequest(TransactionReportRequest src) {
        TransactionReportRequest copy = new TransactionReportRequest();
        copy.setMonthly(src.getMonthly());
        copy.setYearly(src.getYearly());
        copy.setCustom(src.getCustom());
        copy.setReportType(src.getReportType());
        copy.setStartMonth(src.getStartMonth());
        copy.setStartDay(src.getStartDay());
        copy.setStartYear(src.getStartYear());
        copy.setEndMonth(src.getEndMonth());
        copy.setEndDay(src.getEndDay());
        copy.setEndYear(src.getEndYear());
        copy.setConfirm(src.getConfirm());
        return copy;
    }

    private record CustomDateRangeResult(LocalDate startDate, LocalDate endDate, ScreenResponse errorResponse) {
        static CustomDateRangeResult ok(LocalDate startDate, LocalDate endDate) {
            return new CustomDateRangeResult(startDate, endDate, null);
        }

        static CustomDateRangeResult error(ScreenResponse errorResponse) {
            return new CustomDateRangeResult(null, null, errorResponse);
        }
    }
}
