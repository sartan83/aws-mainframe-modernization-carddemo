package com.carddemo.common;

import java.io.Serial;
import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Faithful Java 21 DTO for {@code COCOM01Y.cpy} ({@code CARDDEMO-COMMAREA}).
 * Stored in the HTTP session under {@link #SESSION_ATTRIBUTE_KEY} to preserve
 * CICS pseudo-conversational state across online screen transitions.
 */
public class CardDemoCommarea implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String SESSION_ATTRIBUTE_KEY = "CARDDEMO_COMMAREA";

    public static final String USER_TYPE_ADMIN = "A";
    public static final String USER_TYPE_USER = "U";

    public static final int PGM_CONTEXT_ENTER = 0;
    public static final int PGM_CONTEXT_REENTER = 1;

    // CDEMO-GENERAL-INFO
    private String fromTranId;
    private String fromProgram;
    private String toTranId;
    private String toProgram;
    private String userId;
    private String userType;
    private int pgmContext = PGM_CONTEXT_ENTER;

    // CDEMO-CUSTOMER-INFO
    private String custId;
    private String custFirstName;
    private String custMiddleName;
    private String custLastName;

    // CDEMO-ACCOUNT-INFO
    private String acctId;
    private String acctStatus;

    // CDEMO-CARD-INFO
    private String cardNum;

    // CDEMO-MORE-INFO
    private String lastMap;
    private String lastMapset;

    // Program-specific COMMAREA extension payload (e.g. paging cursors, sub-screen state)
    private Map<String, Object> screenData = new LinkedHashMap<>();

    public CardDemoCommarea() {
    }

    public boolean isAdmin() {
        return USER_TYPE_ADMIN.equalsIgnoreCase(userType);
    }

    public boolean isRegularUser() {
        return USER_TYPE_USER.equalsIgnoreCase(userType);
    }

    public boolean isAuthenticated() {
        return userId != null && !userId.isBlank();
    }

    public boolean isEnter() {
        return pgmContext == PGM_CONTEXT_ENTER;
    }

    public boolean isReenter() {
        return pgmContext == PGM_CONTEXT_REENTER;
    }

    /**
     * Simulates CICS XCTL transition: shifts current target tran/program to
     * {@code fromTranId}/{@code fromProgram}, sets new target, and resets
     * {@code pgmContext} to {@link #PGM_CONTEXT_ENTER}.
     */
    public CardDemoCommarea transitionTo(String nextTranId, String nextProgram) {
        this.fromTranId = this.toTranId;
        this.fromProgram = this.toProgram;
        this.toTranId = nextTranId;
        this.toProgram = nextProgram;
        this.pgmContext = PGM_CONTEXT_ENTER;
        return this;
    }

    public void resetForSignoff() {
        this.fromTranId = null;
        this.fromProgram = null;
        this.toTranId = CardDemoConstants.TRAN_SIGNON;
        this.toProgram = CardDemoConstants.PGM_SIGNON;
        this.userId = null;
        this.userType = null;
        this.pgmContext = PGM_CONTEXT_ENTER;
        this.custId = null;
        this.custFirstName = null;
        this.custMiddleName = null;
        this.custLastName = null;
        this.acctId = null;
        this.acctStatus = null;
        this.cardNum = null;
        this.lastMap = null;
        this.lastMapset = null;
        this.screenData.clear();
    }

    public CardDemoCommarea copy() {
        CardDemoCommarea copy = new CardDemoCommarea();
        copy.fromTranId = this.fromTranId;
        copy.fromProgram = this.fromProgram;
        copy.toTranId = this.toTranId;
        copy.toProgram = this.toProgram;
        copy.userId = this.userId;
        copy.userType = this.userType;
        copy.pgmContext = this.pgmContext;
        copy.custId = this.custId;
        copy.custFirstName = this.custFirstName;
        copy.custMiddleName = this.custMiddleName;
        copy.custLastName = this.custLastName;
        copy.acctId = this.acctId;
        copy.acctStatus = this.acctStatus;
        copy.cardNum = this.cardNum;
        copy.lastMap = this.lastMap;
        copy.lastMapset = this.lastMapset;
        copy.screenData = new LinkedHashMap<>(this.screenData);
        return copy;
    }

    public String getFromTranId() {
        return fromTranId;
    }

    public void setFromTranId(String fromTranId) {
        this.fromTranId = fromTranId;
    }

    public String getFromProgram() {
        return fromProgram;
    }

    public void setFromProgram(String fromProgram) {
        this.fromProgram = fromProgram;
    }

    public String getToTranId() {
        return toTranId;
    }

    public void setToTranId(String toTranId) {
        this.toTranId = toTranId;
    }

    public String getToProgram() {
        return toProgram;
    }

    public void setToProgram(String toProgram) {
        this.toProgram = toProgram;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getUserType() {
        return userType;
    }

    public void setUserType(String userType) {
        this.userType = userType;
    }

    public int getPgmContext() {
        return pgmContext;
    }

    public void setPgmContext(int pgmContext) {
        this.pgmContext = pgmContext;
    }

    public String getCustId() {
        return custId;
    }

    public void setCustId(String custId) {
        this.custId = custId;
    }

    public String getCustFirstName() {
        return custFirstName;
    }

    public void setCustFirstName(String custFirstName) {
        this.custFirstName = custFirstName;
    }

    public String getCustMiddleName() {
        return custMiddleName;
    }

    public void setCustMiddleName(String custMiddleName) {
        this.custMiddleName = custMiddleName;
    }

    public String getCustLastName() {
        return custLastName;
    }

    public void setCustLastName(String custLastName) {
        this.custLastName = custLastName;
    }

    public String getAcctId() {
        return acctId;
    }

    public void setAcctId(String acctId) {
        this.acctId = acctId;
    }

    public String getAcctStatus() {
        return acctStatus;
    }

    public void setAcctStatus(String acctStatus) {
        this.acctStatus = acctStatus;
    }

    public String getCardNum() {
        return cardNum;
    }

    public void setCardNum(String cardNum) {
        this.cardNum = cardNum;
    }

    public String getLastMap() {
        return lastMap;
    }

    public void setLastMap(String lastMap) {
        this.lastMap = lastMap;
    }

    public String getLastMapset() {
        return lastMapset;
    }

    public void setLastMapset(String lastMapset) {
        this.lastMapset = lastMapset;
    }

    public Map<String, Object> getScreenData() {
        return screenData;
    }

    public void setScreenData(Map<String, Object> screenData) {
        this.screenData = screenData == null ? new LinkedHashMap<>() : new LinkedHashMap<>(screenData);
    }

    public void putScreenData(String key, Object value) {
        this.screenData.put(key, value);
    }

    public Object getScreenDataValue(String key) {
        return this.screenData.get(key);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CardDemoCommarea that)) {
            return false;
        }
        return pgmContext == that.pgmContext
                && Objects.equals(fromTranId, that.fromTranId)
                && Objects.equals(fromProgram, that.fromProgram)
                && Objects.equals(toTranId, that.toTranId)
                && Objects.equals(toProgram, that.toProgram)
                && Objects.equals(userId, that.userId)
                && Objects.equals(userType, that.userType)
                && Objects.equals(custId, that.custId)
                && Objects.equals(custFirstName, that.custFirstName)
                && Objects.equals(custMiddleName, that.custMiddleName)
                && Objects.equals(custLastName, that.custLastName)
                && Objects.equals(acctId, that.acctId)
                && Objects.equals(acctStatus, that.acctStatus)
                && Objects.equals(cardNum, that.cardNum)
                && Objects.equals(lastMap, that.lastMap)
                && Objects.equals(lastMapset, that.lastMapset)
                && Objects.equals(screenData, that.screenData);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                fromTranId, fromProgram, toTranId, toProgram, userId, userType, pgmContext,
                custId, custFirstName, custMiddleName, custLastName,
                acctId, acctStatus, cardNum, lastMap, lastMapset, screenData);
    }
}
