package com.carddemo.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "pending_auth_summary")
public class PendingAuthSummaryEntity {

    @Id
    @Column(name = "acct_id", nullable = false)
    private Long acctId;

    @Column(name = "cust_id", nullable = false)
    private Long custId;

    @Column(name = "auth_status", nullable = false, length = 1)
    private String authStatus = " ";

    @Column(name = "acct_status", nullable = false, length = 10)
    private String acctStatus = "";

    @Column(name = "credit_limit", nullable = false, precision = 11, scale = 2)
    private BigDecimal creditLimit = BigDecimal.ZERO.setScale(2);

    @Column(name = "cash_limit", nullable = false, precision = 11, scale = 2)
    private BigDecimal cashLimit = BigDecimal.ZERO.setScale(2);

    @Column(name = "credit_balance", nullable = false, precision = 11, scale = 2)
    private BigDecimal creditBalance = BigDecimal.ZERO.setScale(2);

    @Column(name = "cash_balance", nullable = false, precision = 11, scale = 2)
    private BigDecimal cashBalance = BigDecimal.ZERO.setScale(2);

    @Column(name = "approved_auth_cnt", nullable = false)
    private Integer approvedAuthCnt = 0;

    @Column(name = "declined_auth_cnt", nullable = false)
    private Integer declinedAuthCnt = 0;

    @Column(name = "approved_auth_amt", nullable = false, precision = 11, scale = 2)
    private BigDecimal approvedAuthAmt = BigDecimal.ZERO.setScale(2);

    @Column(name = "declined_auth_amt", nullable = false, precision = 11, scale = 2)
    private BigDecimal declinedAuthAmt = BigDecimal.ZERO.setScale(2);

    public PendingAuthSummaryEntity() {
    }

    public Long getAcctId() {
        return acctId;
    }

    public void setAcctId(Long acctId) {
        this.acctId = acctId;
    }

    public Long getCustId() {
        return custId;
    }

    public void setCustId(Long custId) {
        this.custId = custId;
    }

    public String getAuthStatus() {
        return authStatus;
    }

    public void setAuthStatus(String authStatus) {
        this.authStatus = authStatus;
    }

    public String getAcctStatus() {
        return acctStatus;
    }

    public void setAcctStatus(String acctStatus) {
        this.acctStatus = acctStatus;
    }

    public BigDecimal getCreditLimit() {
        return creditLimit;
    }

    public void setCreditLimit(BigDecimal creditLimit) {
        this.creditLimit = creditLimit;
    }

    public BigDecimal getCashLimit() {
        return cashLimit;
    }

    public void setCashLimit(BigDecimal cashLimit) {
        this.cashLimit = cashLimit;
    }

    public BigDecimal getCreditBalance() {
        return creditBalance;
    }

    public void setCreditBalance(BigDecimal creditBalance) {
        this.creditBalance = creditBalance;
    }

    public BigDecimal getCashBalance() {
        return cashBalance;
    }

    public void setCashBalance(BigDecimal cashBalance) {
        this.cashBalance = cashBalance;
    }

    public Integer getApprovedAuthCnt() {
        return approvedAuthCnt;
    }

    public void setApprovedAuthCnt(Integer approvedAuthCnt) {
        this.approvedAuthCnt = approvedAuthCnt;
    }

    public Integer getDeclinedAuthCnt() {
        return declinedAuthCnt;
    }

    public void setDeclinedAuthCnt(Integer declinedAuthCnt) {
        this.declinedAuthCnt = declinedAuthCnt;
    }

    public BigDecimal getApprovedAuthAmt() {
        return approvedAuthAmt;
    }

    public void setApprovedAuthAmt(BigDecimal approvedAuthAmt) {
        this.approvedAuthAmt = approvedAuthAmt;
    }

    public BigDecimal getDeclinedAuthAmt() {
        return declinedAuthAmt;
    }

    public void setDeclinedAuthAmt(BigDecimal declinedAuthAmt) {
        this.declinedAuthAmt = declinedAuthAmt;
    }
}
