package com.carddemo.online.accounts;

import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.online.accounts.dto.AccountUpdateForm;
import com.carddemo.online.accounts.dto.AccountUpdateRequest;

import java.math.BigDecimal;
import java.time.LocalDate;

public final class AccountTestFixtures {

    public static final long ACCT_ID = 10000000001L;
    public static final String ACCT_ID_STR = "10000000001";
    public static final long CUST_ID = 100000001L;
    public static final String CARD_NUM = "4000100020003001";

    private AccountTestFixtures() {
    }

    public static CardXrefEntity sampleXref() {
        CardXrefEntity xref = new CardXrefEntity();
        xref.setCardNum(CARD_NUM);
        xref.setAcctId(ACCT_ID);
        xref.setCustId(CUST_ID);
        return xref;
    }

    public static AccountEntity sampleAccount() {
        AccountEntity acct = new AccountEntity();
        acct.setAcctId(ACCT_ID);
        acct.setActiveStatus("Y");
        acct.setCurrBal(new BigDecimal("1250.50"));
        acct.setCreditLimit(new BigDecimal("5000.00"));
        acct.setCashCreditLimit(new BigDecimal("1000.00"));
        acct.setOpenDate("2020-03-15");
        acct.setExpirationDate("2028-03-31");
        acct.setReissueDate("2024-03-01");
        acct.setCurrCycCredit(new BigDecimal("200.00"));
        acct.setCurrCycDebit(new BigDecimal("450.25"));
        acct.setAddrZip("10001");
        acct.setGroupId("A000000001");
        return acct;
    }

    public static CustomerEntity sampleCustomer() {
        CustomerEntity cust = new CustomerEntity();
        cust.setCustId(CUST_ID);
        cust.setFirstName("Jane");
        cust.setMiddleName("Marie");
        cust.setLastName("Doe");
        cust.setAddrLine1("123 Main Street");
        cust.setAddrLine2("Apt 4B");
        cust.setAddrLine3("New York");
        cust.setAddrStateCd("NY");
        cust.setAddrCountryCd("USA");
        cust.setAddrZip("10001");
        cust.setPhoneNum1("(212)555-0199");
        cust.setPhoneNum2("(646)555-0144");
        cust.setSsn("123456789");
        cust.setGovtIssuedId("DL99887766");
        cust.setDobYyyyMmDd("1985-07-20");
        cust.setEftAccountId("1234567890");
        cust.setPriCardHolderInd("Y");
        cust.setFicoCreditScore(740);
        return cust;
    }

    public static AccountUpdateForm sampleUpdateForm() {
        return AccountUpdateForm.fromEntities(sampleAccount(), sampleCustomer());
    }

    public static AccountUpdateRequest sampleUpdateRequest() {
        AccountUpdateRequest req = new AccountUpdateRequest();
        req.setActiveStatus("Y");
        req.setCreditLimit("6500.00");
        req.setCashCreditLimit("1000.00");
        req.setCurrBal("1250.50");
        req.setCurrCycCredit("200.00");
        req.setCurrCycDebit("450.25");
        req.setOpenDate("2020-03-15");
        req.setExpirationDate("2028-03-31");
        req.setReissueDate("2024-03-01");
        req.setGroupId("A000000001");
        req.setSsn("123-45-6789");
        req.setDob("1985-07-20");
        req.setFicoScore("760");
        req.setFirstName("Jane");
        req.setMiddleName("Marie");
        req.setLastName("Doe");
        req.setAddrLine1("123 Main Street");
        req.setAddrLine2("Apt 4B");
        req.setAddrLine3("New York");
        req.setAddrState("NY");
        req.setAddrZip("10001");
        req.setAddrCountry("USA");
        req.setPhoneNum1("(212)555-0199");
        req.setPhoneNum2("(646)555-0144");
        req.setGovtIssuedId("DL99887766");
        req.setEftAccountId("1234567890");
        req.setPriCardHolderInd("Y");
        return req;
    }
}
