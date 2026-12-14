package com.carddemo.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "trantype")
public class TransactionTypeEntity {

    @Id
    @Column(name = "tran_type", nullable = false, length = 2)
    private String tranType;

    @Column(name = "tran_type_desc", nullable = false, length = 50)
    private String tranTypeDesc;

    public TransactionTypeEntity() {
    }

    public TransactionTypeEntity(String tranType, String tranTypeDesc) {
        this.tranType = tranType;
        this.tranTypeDesc = tranTypeDesc;
    }

    public String getTranType() {
        return tranType;
    }

    public void setTranType(String tranType) {
        this.tranType = tranType;
    }

    public String getTranTypeDesc() {
        return tranTypeDesc;
    }

    public void setTranTypeDesc(String tranTypeDesc) {
        this.tranTypeDesc = tranTypeDesc;
    }
}
