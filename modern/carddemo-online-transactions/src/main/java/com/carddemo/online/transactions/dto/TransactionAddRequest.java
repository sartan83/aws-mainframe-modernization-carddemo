package com.carddemo.online.transactions.dto;

/**
 * Input form / request payload for {@code COTRN02C} (Add Transaction).
 * All fields are kept as strings to preserve exact COBOL character-level
 * validation semantics and error messages.
 */
public class TransactionAddRequest {

    private String acctId;
    private String cardNum;
    private String tranTypeCd;
    private String tranCatCd;
    private String tranSource;
    private String tranDesc;
    private String tranAmt;
    private String tranOrigDate;
    private String tranProcDate;
    private String merchantId;
    private String merchantName;
    private String merchantCity;
    private String merchantZip;
    private String confirm;

    public TransactionAddRequest() {
    }

    public String getAcctId() {
        return acctId;
    }

    public void setAcctId(String acctId) {
        this.acctId = acctId;
    }

    public String getCardNum() {
        return cardNum;
    }

    public void setCardNum(String cardNum) {
        this.cardNum = cardNum;
    }

    public String getTranTypeCd() {
        return tranTypeCd;
    }

    public void setTranTypeCd(String tranTypeCd) {
        this.tranTypeCd = tranTypeCd;
    }

    public String getTranCatCd() {
        return tranCatCd;
    }

    public void setTranCatCd(String tranCatCd) {
        this.tranCatCd = tranCatCd;
    }

    public String getTranSource() {
        return tranSource;
    }

    public void setTranSource(String tranSource) {
        this.tranSource = tranSource;
    }

    public String getTranDesc() {
        return tranDesc;
    }

    public void setTranDesc(String tranDesc) {
        this.tranDesc = tranDesc;
    }

    public String getTranAmt() {
        return tranAmt;
    }

    public void setTranAmt(String tranAmt) {
        this.tranAmt = tranAmt;
    }

    public String getTranOrigDate() {
        return tranOrigDate;
    }

    public void setTranOrigDate(String tranOrigDate) {
        this.tranOrigDate = tranOrigDate;
    }

    public String getTranProcDate() {
        return tranProcDate;
    }

    public void setTranProcDate(String tranProcDate) {
        this.tranProcDate = tranProcDate;
    }

    public String getMerchantId() {
        return merchantId;
    }

    public void setMerchantId(String merchantId) {
        this.merchantId = merchantId;
    }

    public String getMerchantName() {
        return merchantName;
    }

    public void setMerchantName(String merchantName) {
        this.merchantName = merchantName;
    }

    public String getMerchantCity() {
        return merchantCity;
    }

    public void setMerchantCity(String merchantCity) {
        this.merchantCity = merchantCity;
    }

    public String getMerchantZip() {
        return merchantZip;
    }

    public void setMerchantZip(String merchantZip) {
        this.merchantZip = merchantZip;
    }

    public String getConfirm() {
        return confirm;
    }

    public void setConfirm(String confirm) {
        this.confirm = confirm;
    }
}
