package com.carddemo.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

@Entity
@Table(name = "trancatg")
@IdClass(TransactionCategoryId.class)
public class TransactionCategoryEntity {

    @Id
    @Column(name = "tran_type", nullable = false, length = 2)
    private String tranType;

    @Id
    @Column(name = "tran_cat_cd", nullable = false)
    private Integer tranCatCd;

    @Column(name = "tran_cat_type_desc", nullable = false, length = 50)
    private String tranCatTypeDesc;

    public TransactionCategoryEntity() {
    }

    public TransactionCategoryEntity(String tranType, Integer tranCatCd, String tranCatTypeDesc) {
        this.tranType = tranType;
        this.tranCatCd = tranCatCd;
        this.tranCatTypeDesc = tranCatTypeDesc;
    }

    public String getTranType() {
        return tranType;
    }

    public void setTranType(String tranType) {
        this.tranType = tranType;
    }

    public Integer getTranCatCd() {
        return tranCatCd;
    }

    public void setTranCatCd(Integer tranCatCd) {
        this.tranCatCd = tranCatCd;
    }

    public String getTranCatTypeDesc() {
        return tranCatTypeDesc;
    }

    public void setTranCatTypeDesc(String tranCatTypeDesc) {
        this.tranCatTypeDesc = tranCatTypeDesc;
    }
}
