package com.carddemo.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "tcatbalf")
@IdClass(TransactionCategoryBalanceId.class)
public class TransactionCategoryBalanceEntity {

    @Id
    @Column(name = "acct_id", nullable = false)
    private Long acctId;

    @Id
    @Column(name = "tran_type_cd", nullable = false, length = 2)
    private String tranTypeCd;

    @Id
    @Column(name = "tran_cat_cd", nullable = false)
    private Integer tranCatCd;

    @Column(name = "tran_cat_bal", nullable = false, precision = 11, scale = 2)
    private BigDecimal tranCatBal = BigDecimal.ZERO.setScale(2);

    public TransactionCategoryBalanceEntity() {
    }

    public TransactionCategoryBalanceEntity(Long acctId, String tranTypeCd, Integer tranCatCd, BigDecimal tranCatBal) {
        this.acctId = acctId;
        this.tranTypeCd = tranTypeCd;
        this.tranCatCd = tranCatCd;
        this.tranCatBal = tranCatBal;
    }

    public Long getAcctId() {
        return acctId;
    }

    public void setAcctId(Long acctId) {
        this.acctId = acctId;
    }

    public String getTranTypeCd() {
        return tranTypeCd;
    }

    public void setTranTypeCd(String tranTypeCd) {
        this.tranTypeCd = tranTypeCd;
    }

    public Integer getTranCatCd() {
        return tranCatCd;
    }

    public void setTranCatCd(Integer tranCatCd) {
        this.tranCatCd = tranCatCd;
    }

    public BigDecimal getTranCatBal() {
        return tranCatBal;
    }

    public void setTranCatBal(BigDecimal tranCatBal) {
        this.tranCatBal = tranCatBal;
    }
}
