package com.carddemo.online.accounts.dto;

import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.online.accounts.validation.AccountValidationService;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Editable screen form backing {@code COACTUPC} ({@code COACTUP.bms}), preserving
 * split date, SSN, and US phone inputs for exact BMS screen parity.
 */
public class AccountUpdateForm implements Serializable {

    private static final long serialVersionUID = 1L;

    // Account fields
    private String acctId = "";
    private String activeStatus = "";
    private String creditLimit = "";
    private String cashCreditLimit = "";
    private String currBal = "";
    private String currCycCredit = "";
    private String currCycDebit = "";
    private String openYear = "";
    private String openMonth = "";
    private String openDay = "";
    private String expYear = "";
    private String expMonth = "";
    private String expDay = "";
    private String reissueYear = "";
    private String reissueMonth = "";
    private String reissueDay = "";
    private String groupId = "";

    // Customer fields
    private String custId = "";
    private String ssn1 = "";
    private String ssn2 = "";
    private String ssn3 = "";
    private String dobYear = "";
    private String dobMonth = "";
    private String dobDay = "";
    private String ficoScore = "";
    private String firstName = "";
    private String middleName = "";
    private String lastName = "";
    private String addrLine1 = "";
    private String addrLine2 = "";
    private String addrLine3 = "";
    private String addrState = "";
    private String addrZip = "";
    private String addrCountry = "";
    private String phone1A = "";
    private String phone1B = "";
    private String phone1C = "";
    private String phone2A = "";
    private String phone2B = "";
    private String phone2C = "";
    private String govtIssuedId = "";
    private String eftAccountId = "";
    private String priCardHolderInd = "";

    public static AccountUpdateForm fromEntities(AccountEntity acct, CustomerEntity cust) {
        AccountUpdateForm form = new AccountUpdateForm();
        form.setAcctId(AccountValidationService.formatAcctId(acct.getAcctId()));
        form.setActiveStatus(safe(acct.getActiveStatus()));
        form.setCreditLimit(AccountValidationService.formatSignedAmount(acct.getCreditLimit()));
        form.setCashCreditLimit(AccountValidationService.formatSignedAmount(acct.getCashCreditLimit()));
        form.setCurrBal(AccountValidationService.formatSignedAmount(acct.getCurrBal()));
        form.setCurrCycCredit(AccountValidationService.formatSignedAmount(acct.getCurrCycCredit()));
        form.setCurrCycDebit(AccountValidationService.formatSignedAmount(acct.getCurrCycDebit()));
        setDateParts(acct.getOpenDate(), form::setOpenYear, form::setOpenMonth, form::setOpenDay);
        setDateParts(acct.getExpirationDate(), form::setExpYear, form::setExpMonth, form::setExpDay);
        setDateParts(acct.getReissueDate(), form::setReissueYear, form::setReissueMonth, form::setReissueDay);
        form.setGroupId(safe(acct.getGroupId()));

        form.setCustId(AccountValidationService.formatCustId(cust.getCustId()));
        String[] ssnParts = AccountValidationService.splitSsn(cust.getSsn());
        form.setSsn1(ssnParts[0]);
        form.setSsn2(ssnParts[1]);
        form.setSsn3(ssnParts[2]);
        setDateParts(cust.getDobYyyyMmDd(), form::setDobYear, form::setDobMonth, form::setDobDay);
        form.setFicoScore(cust.getFicoCreditScore() == null ? "" : String.format(Locale.ROOT, "%03d", cust.getFicoCreditScore()));
        form.setFirstName(safe(cust.getFirstName()));
        form.setMiddleName(safe(cust.getMiddleName()));
        form.setLastName(safe(cust.getLastName()));
        form.setAddrLine1(safe(cust.getAddrLine1()));
        form.setAddrLine2(safe(cust.getAddrLine2()));
        form.setAddrLine3(safe(cust.getAddrLine3()));
        form.setAddrState(safe(cust.getAddrStateCd()));
        form.setAddrZip(safe(cust.getAddrZip()));
        form.setAddrCountry(safe(cust.getAddrCountryCd()));
        String[] p1 = AccountValidationService.splitPhone(cust.getPhoneNum1());
        form.setPhone1A(p1[0]);
        form.setPhone1B(p1[1]);
        form.setPhone1C(p1[2]);
        String[] p2 = AccountValidationService.splitPhone(cust.getPhoneNum2());
        form.setPhone2A(p2[0]);
        form.setPhone2B(p2[1]);
        form.setPhone2C(p2[2]);
        form.setGovtIssuedId(safe(cust.getGovtIssuedId()));
        form.setEftAccountId(safe(cust.getEftAccountId()));
        form.setPriCardHolderInd(safe(cust.getPriCardHolderInd()));
        return form;
    }

    private static void setDateParts(
            String isoDate,
            java.util.function.Consumer<String> yearSetter,
            java.util.function.Consumer<String> monthSetter,
            java.util.function.Consumer<String> daySetter) {
        String[] parts = AccountValidationService.splitIsoDate(isoDate);
        yearSetter.accept(parts[0]);
        monthSetter.accept(parts[1]);
        daySetter.accept(parts[2]);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    public String getAcctId() {
        return acctId;
    }

    public void setAcctId(String acctId) {
        this.acctId = acctId;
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

    public String getOpenYear() {
        return openYear;
    }

    public void setOpenYear(String openYear) {
        this.openYear = openYear;
    }

    public String getOpenMonth() {
        return openMonth;
    }

    public void setOpenMonth(String openMonth) {
        this.openMonth = openMonth;
    }

    public String getOpenDay() {
        return openDay;
    }

    public void setOpenDay(String openDay) {
        this.openDay = openDay;
    }

    public String getExpYear() {
        return expYear;
    }

    public void setExpYear(String expYear) {
        this.expYear = expYear;
    }

    public String getExpMonth() {
        return expMonth;
    }

    public void setExpMonth(String expMonth) {
        this.expMonth = expMonth;
    }

    public String getExpDay() {
        return expDay;
    }

    public void setExpDay(String expDay) {
        this.expDay = expDay;
    }

    public String getReissueYear() {
        return reissueYear;
    }

    public void setReissueYear(String reissueYear) {
        this.reissueYear = reissueYear;
    }

    public String getReissueMonth() {
        return reissueMonth;
    }

    public void setReissueMonth(String reissueMonth) {
        this.reissueMonth = reissueMonth;
    }

    public String getReissueDay() {
        return reissueDay;
    }

    public void setReissueDay(String reissueDay) {
        this.reissueDay = reissueDay;
    }

    public String getGroupId() {
        return groupId;
    }

    public void setGroupId(String groupId) {
        this.groupId = groupId;
    }

    public String getCustId() {
        return custId;
    }

    public void setCustId(String custId) {
        this.custId = custId;
    }

    public String getSsn1() {
        return ssn1;
    }

    public void setSsn1(String ssn1) {
        this.ssn1 = ssn1;
    }

    public String getSsn2() {
        return ssn2;
    }

    public void setSsn2(String ssn2) {
        this.ssn2 = ssn2;
    }

    public String getSsn3() {
        return ssn3;
    }

    public void setSsn3(String ssn3) {
        this.ssn3 = ssn3;
    }

    public String getDobYear() {
        return dobYear;
    }

    public void setDobYear(String dobYear) {
        this.dobYear = dobYear;
    }

    public String getDobMonth() {
        return dobMonth;
    }

    public void setDobMonth(String dobMonth) {
        this.dobMonth = dobMonth;
    }

    public String getDobDay() {
        return dobDay;
    }

    public void setDobDay(String dobDay) {
        this.dobDay = dobDay;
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

    public String getPhone1A() {
        return phone1A;
    }

    public void setPhone1A(String phone1A) {
        this.phone1A = phone1A;
    }

    public String getPhone1B() {
        return phone1B;
    }

    public void setPhone1B(String phone1B) {
        this.phone1B = phone1B;
    }

    public String getPhone1C() {
        return phone1C;
    }

    public void setPhone1C(String phone1C) {
        this.phone1C = phone1C;
    }

    public String getPhone2A() {
        return phone2A;
    }

    public void setPhone2A(String phone2A) {
        this.phone2A = phone2A;
    }

    public String getPhone2B() {
        return phone2B;
    }

    public void setPhone2B(String phone2B) {
        this.phone2B = phone2B;
    }

    public String getPhone2C() {
        return phone2C;
    }

    public void setPhone2C(String phone2C) {
        this.phone2C = phone2C;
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
}
