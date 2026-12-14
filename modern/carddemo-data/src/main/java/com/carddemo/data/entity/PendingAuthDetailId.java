package com.carddemo.data.entity;

import java.io.Serializable;
import java.util.Objects;

public class PendingAuthDetailId implements Serializable {

    private Long acctId;
    private Integer authDate9c;
    private Integer authTime9c;

    public PendingAuthDetailId() {
    }

    public PendingAuthDetailId(Long acctId, Integer authDate9c, Integer authTime9c) {
        this.acctId = acctId;
        this.authDate9c = authDate9c;
        this.authTime9c = authTime9c;
    }

    public Long getAcctId() {
        return acctId;
    }

    public void setAcctId(Long acctId) {
        this.acctId = acctId;
    }

    public Integer getAuthDate9c() {
        return authDate9c;
    }

    public void setAuthDate9c(Integer authDate9c) {
        this.authDate9c = authDate9c;
    }

    public Integer getAuthTime9c() {
        return authTime9c;
    }

    public void setAuthTime9c(Integer authTime9c) {
        this.authTime9c = authTime9c;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PendingAuthDetailId that)) return false;
        return Objects.equals(acctId, that.acctId)
                && Objects.equals(authDate9c, that.authDate9c)
                && Objects.equals(authTime9c, that.authTime9c);
    }

    @Override
    public int hashCode() {
        return Objects.hash(acctId, authDate9c, authTime9c);
    }
}
