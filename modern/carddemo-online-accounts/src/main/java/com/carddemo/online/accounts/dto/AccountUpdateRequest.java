package com.carddemo.online.accounts.dto;

import com.carddemo.online.accounts.validation.AccountValidationService;

/**
 * REST request payload for {@code PUT /api/accounts/{acctId}}.
 * Supports standard ISO date strings ({@code YYYY-MM-DD}), SSN as {@code XXX-XX-XXXX} or 9 digits,
 * phone numbers as {@code (AAA)BBB-CCCC} or 10 digits, and an optional {@code expectedSnapshot}
 * for optimistic concurrency checking mirroring {@code COACTUPC} {@code 9700-CHECK-CHANGE-IN-REC}.
 */
public class AccountUpdateRequest {

    private String activeStatus;
    private String creditLimit;
    private String cashCreditLimit;
    private String currBal;
    private String currCycCredit;
    private String currCycDebit;
    private String openDate;
    private String expirationDate;
    private String reissueDate;
    private String groupId;

    private String ssn;
    private String dob;
    private String ficoScore;
    private String firstName;
    private String middleName;
    private String lastName;
    private String addrLine1;
    private String addrLine2;
    private String addrLine3;
    private String addrState;
    private String addrZip;
    private String addrCountry;
    private String phoneNum1;
    private String phoneNum2;
    private String govtIssuedId;
    private String eftAccountId;
    private String priCardHolderInd;

    private AccountSnapshot expectedSnapshot;

    /**
     * Converts this REST payload into an {@link AccountUpdateForm} so REST and UI share
     * the exact same COBOL validation pipeline.
     */
    public AccountUpdateForm toForm(String acctId, String custId) {
        AccountUpdateForm form = new AccountUpdateForm();
        form.setAcctId(acctId);
        form.setCustId(custId);
        form.setActiveStatus(activeStatus);
        form.setCreditLimit(creditLimit);
        form.setCashCreditLimit(cashCreditLimit);
        form.setCurrBal(currBal);
        form.setCurrCycCredit(currCycCredit);
        form.setCurrCycDebit(currCycDebit);
        splitIsoDate(openDate, form::setOpenYear, form::setOpenMonth, form::setOpenDay);
        splitIsoDate(expirationDate, form::setExpYear, form::setExpMonth, form::setExpDay);
        splitIsoDate(reissueDate, form::setReissueYear, form::setReissueMonth, form::setReissueDay);
        form.setGroupId(groupId);

        splitSsnString(ssn, form);
        splitIsoDate(dob, form::setDobYear, form::setDobMonth, form::setDobDay);
        form.setFicoScore(ficoScore);
        form.setFirstName(firstName);
        form.setMiddleName(middleName);
        form.setLastName(lastName);
        form.setAddrLine1(addrLine1);
        form.setAddrLine2(addrLine2);
        form.setAddrLine3(addrLine3);
        form.setAddrState(addrState);
        form.setAddrZip(addrZip);
        form.setAddrCountry(addrCountry);

        String[] p1 = AccountValidationService.splitPhone(phoneNum1);
        form.setPhone1A(p1[0]);
        form.setPhone1B(p1[1]);
        form.setPhone1C(p1[2]);

        String[] p2 = AccountValidationService.splitPhone(phoneNum2);
        form.setPhone2A(p2[0]);
        form.setPhone2B(p2[1]);
        form.setPhone2C(p2[2]);

        form.setGovtIssuedId(govtIssuedId);
        form.setEftAccountId(eftAccountId);
        form.setPriCardHolderInd(priCardHolderInd);
        return form;
    }

    private static void splitIsoDate(
            String rawDate,
            java.util.function.Consumer<String> yearSetter,
            java.util.function.Consumer<String> monthSetter,
            java.util.function.Consumer<String> daySetter) {
        String trimmed = AccountValidationService.safeTrim(rawDate);
        if (trimmed.isEmpty()) {
            return;
        }
        String[] parts = trimmed.split("-", -1);
        if (parts.length == 3) {
            yearSetter.accept(parts[0]);
            monthSetter.accept(parts[1]);
            daySetter.accept(parts[2]);
        } else {
            yearSetter.accept(trimmed);
        }
    }

    private static void splitSsnString(String rawSsn, AccountUpdateForm form) {
        String trimmed = AccountValidationService.safeTrim(rawSsn);
        if (trimmed.isEmpty()) {
            return;
        }
        String[] dashParts = trimmed.split("-", -1);
        if (dashParts.length == 3) {
            form.setSsn1(dashParts[0]);
            form.setSsn2(dashParts[1]);
            form.setSsn3(dashParts[2]);
            return;
        }
        if (trimmed.length() == 9) {
            form.setSsn1(trimmed.substring(0, 3));
            form.setSsn2(trimmed.substring(3, 5));
            form.setSsn3(trimmed.substring(5, 9));
            return;
        }
        form.setSsn1(trimmed);
    }

    public String getActiveStatus() {
        return activeStatus;
    }

    public void setActiveStatus(String activeStatus) {
        this.activeStatus = activeStatus;
    }

    public String getCreditLimit() {
        return creditLimit;
    }

    public void setCreditLimit(String creditLimit) {
        this.creditLimit = creditLimit;
    }

    public String getCashCreditLimit() {
        return cashCreditLimit;
    }

    public void setCashCreditLimit(String cashCreditLimit) {
        this.cashCreditLimit = cashCreditLimit;
    }

    public String getCurrBal() {
        return currBal;
    }

    public void setCurrBal(String currBal) {
        this.currBal = currBal;
    }

    public String getCurrCycCredit() {
        return currCycCredit;
    }

    public void setCurrCycCredit(String currCycCredit) {
        this.currCycCredit = currCycCredit;
    }

    public String getCurrCycDebit() {
        return currCycDebit;
    }

    public void setCurrCycDebit(String currCycDebit) {
        this.currCycDebit = currCycDebit;
    }

    public String getOpenDate() {
        return openDate;
    }

    public void setOpenDate(String openDate) {
        this.openDate = openDate;
    }

    public String getExpirationDate() {
        return expirationDate;
    }

    public void setExpirationDate(String expirationDate) {
        this.expirationDate = expirationDate;
    }

    public String getReissueDate() {
        return reissueDate;
    }

    public void setReissueDate(String reissueDate) {
        this.reissueDate = reissueDate;
    }

    public String getGroupId() {
        return groupId;
    }

    public void setGroupId(String groupId) {
        this.groupId = groupId;
    }

    public String getSsn() {
        return ssn;
    }

    public void setSsn(String ssn) {
        this.ssn = ssn;
    }

    public String getDob() {
        return dob;
    }

    public void setDob(String dob) {
        this.dob = dob;
    }

    public String getFicoScore() {
        return ficoScore;
    }

    public void setFicoScore(String ficoScore) {
        this.ficoScore = ficoScore;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getMiddleName() {
        return middleName;
    }

    public void setMiddleName(String middleName) {
        this.middleName = middleName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getAddrLine1() {
        return addrLine1;
    }

    public void setAddrLine1(String addrLine1) {
        this.addrLine1 = addrLine1;
    }

    public String getAddrLine2() {
        return addrLine2;
    }

    public void setAddrLine2(String addrLine2) {
        this.addrLine2 = addrLine2;
    }

    public String getAddrLine3() {
        return addrLine3;
    }

    public void setAddrLine3(String addrLine3) {
        this.addrLine3 = addrLine3;
    }

    public String getAddrState() {
        return addrState;
    }

    public void setAddrState(String addrState) {
        this.addrState = addrState;
    }

    public String getAddrZip() {
        return addrZip;
    }

    public void setAddrZip(String addrZip) {
        this.addrZip = addrZip;
    }

    public String getAddrCountry() {
        return addrCountry;
    }

    public void setAddrCountry(String addrCountry) {
        this.addrCountry = addrCountry;
    }

    public String getPhoneNum1() {
        return phoneNum1;
    }

    public void setPhoneNum1(String phoneNum1) {
        this.phoneNum1 = phoneNum1;
    }

    public String getPhoneNum2() {
        return phoneNum2;
    }

    public void setPhoneNum2(String phoneNum2) {
        this.phoneNum2 = phoneNum2;
    }

    public String getGovtIssuedId() {
        return govtIssuedId;
    }

    public void setGovtIssuedId(String govtIssuedId) {
        this.govtIssuedId = govtIssuedId;
    }

    public String getEftAccountId() {
        return eftAccountId;
    }

    public void setEftAccountId(String eftAccountId) {
        this.eftAccountId = eftAccountId;
    }

    public String getPriCardHolderInd() {
        return priCardHolderInd;
    }

    public void setPriCardHolderInd(String priCardHolderInd) {
        this.priCardHolderInd = priCardHolderInd;
    }

    public AccountSnapshot getExpectedSnapshot() {
        return expectedSnapshot;
    }

    public void setExpectedSnapshot(AccountSnapshot expectedSnapshot) {
        this.expectedSnapshot = expectedSnapshot;
    }
}
