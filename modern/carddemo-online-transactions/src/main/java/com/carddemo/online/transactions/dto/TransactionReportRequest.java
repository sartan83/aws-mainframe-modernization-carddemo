package com.carddemo.online.transactions.dto;

/**
 * Input form / request payload for {@code CORPT00C} (Transaction Reports).
 * Supports both BMS-style selection flags ({@code monthly}/{@code yearly}/{@code custom}
 * with {@code MM}/{@code DD}/{@code YYYY} fields) and REST-style {@code reportType}.
 */
public class TransactionReportRequest {

    private String monthly;
    private String yearly;
    private String custom;
    private TransactionReportType reportType;

    private String startMonth;
    private String startDay;
    private String startYear;

    private String endMonth;
    private String endDay;
    private String endYear;

    private String confirm;

    public TransactionReportRequest() {
    }

    public String getMonthly() {
        return monthly;
    }

    public void setMonthly(String monthly) {
        this.monthly = monthly;
    }

    public String getYearly() {
        return yearly;
    }

    public void setYearly(String yearly) {
        this.yearly = yearly;
    }

    public String getCustom() {
        return custom;
    }

    public void setCustom(String custom) {
        this.custom = custom;
    }

    public TransactionReportType getReportType() {
        return reportType;
    }

    public void setReportType(TransactionReportType reportType) {
        this.reportType = reportType;
    }

    public String getStartMonth() {
        return startMonth;
    }

    public void setStartMonth(String startMonth) {
        this.startMonth = startMonth;
    }

    public String getStartDay() {
        return startDay;
    }

    public void setStartDay(String startDay) {
        this.startDay = startDay;
    }

    public String getStartYear() {
        return startYear;
    }

    public void setStartYear(String startYear) {
        this.startYear = startYear;
    }

    public String getEndMonth() {
        return endMonth;
    }

    public void setEndMonth(String endMonth) {
        this.endMonth = endMonth;
    }

    public String getEndDay() {
        return endDay;
    }

    public void setEndDay(String endDay) {
        this.endDay = endDay;
    }

    public String getEndYear() {
        return endYear;
    }

    public void setEndYear(String endYear) {
        this.endYear = endYear;
    }

    public String getConfirm() {
        return confirm;
    }

    public void setConfirm(String confirm) {
        this.confirm = confirm;
    }
}
