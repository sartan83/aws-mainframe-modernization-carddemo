package com.carddemo.data.entity;

import java.io.Serializable;
import java.util.Objects;

public class TransactionCategoryId implements Serializable {

    private String tranType;
    private Integer tranCatCd;

    public TransactionCategoryId() {
    }

    public TransactionCategoryId(String tranType, Integer tranCatCd) {
        this.tranType = tranType;
        this.tranCatCd = tranCatCd;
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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof TransactionCategoryId that)) return false;
        return Objects.equals(tranType, that.tranType) && Objects.equals(tranCatCd, that.tranCatCd);
    }

    @Override
    public int hashCode() {
        return Objects.hash(tranType, tranCatCd);
    }
}
