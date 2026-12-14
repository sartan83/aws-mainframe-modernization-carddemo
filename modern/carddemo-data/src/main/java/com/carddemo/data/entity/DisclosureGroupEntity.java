package com.carddemo.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "discgrp")
@IdClass(DisclosureGroupId.class)
public class DisclosureGroupEntity {

    @Id
    @Column(name = "acct_group_id", nullable = false, length = 10)
    private String acctGroupId;

    @Id
    @Column(name = "tran_type_cd", nullable = false, length = 2)
    private String tranTypeCd;

    @Id
    @Column(name = "tran_cat_cd", nullable = false)
    private Integer tranCatCd;

    @Column(name = "int_rate", nullable = false, precision = 6, scale = 2)
    private BigDecimal intRate = BigDecimal.ZERO.setScale(2);

    public DisclosureGroupEntity() {
    }

    public DisclosureGroupEntity(String acctGroupId, String tranTypeCd, Integer tranCatCd, BigDecimal intRate) {
        this.acctGroupId = acctGroupId;
        this.tranTypeCd = tranTypeCd;
        this.tranCatCd = tranCatCd;
        this.intRate = intRate;
    }

    public String getAcctGroupId() {
        return acctGroupId;
    }

    public void setAcctGroupId(String acctGroupId) {
        this.acctGroupId = acctGroupId;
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

    public BigDecimal getIntRate() {
        return intRate;
    }

    public void setIntRate(BigDecimal intRate) {
        this.intRate = intRate;
    }
}
