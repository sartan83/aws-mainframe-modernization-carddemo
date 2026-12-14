package com.carddemo.online.accounts.dto;

import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.online.accounts.validation.AccountValidationService;

import java.math.BigDecimal;

/**
 * Read-only view DTO combining {@code cardxref}, {@code acctdat}, and {@code custdat}
 * for {@code COACTVWC} ({@code COACTVW.bms}) and {@code GET /api/accounts/{acctId}}.
 */
public record AccountViewDto(
        String acctId,
        String cardNum,
        String activeStatus,
        String openDate,
        String expirationDate,
        String reissueDate,
        BigDecimal creditLimit,
        String creditLimitFormatted,
        BigDecimal cashCreditLimit,
        String cashCreditLimitFormatted,
        BigDecimal currBal,
        String currBalFormatted,
        BigDecimal currCycCredit,
        String currCycCreditFormatted,
        BigDecimal currCycDebit,
        String currCycDebitFormatted,
        String groupId,
        String custId,
        String ssnFormatted,
        String dob,
        Integer ficoScore,
        String firstName,
        String middleName,
        String lastName,
        String addrLine1,
        String addrLine2,
        String addrLine3,
        String addrState,
        String addrZip,
        String addrCountry,
        String phoneNum1,
        String phoneNum2,
        String govtIssuedId,
        String eftAccountId,
        String priCardHolderInd
) {

    public static AccountViewDto from(CardXrefEntity xref, AccountEntity acct, CustomerEntity cust) {
        return new AccountViewDto(
                AccountValidationService.formatAcctId(acct.getAcctId()),
                xref != null ? safe(xref.getCardNum()) : "",
                safe(acct.getActiveStatus()),
                safe(acct.getOpenDate()),
                safe(acct.getExpirationDate()),
                safe(acct.getReissueDate()),
                acct.getCreditLimit(),
                AccountValidationService.formatSignedAmount(acct.getCreditLimit()),
                acct.getCashCreditLimit(),
                AccountValidationService.formatSignedAmount(acct.getCashCreditLimit()),
                acct.getCurrBal(),
                AccountValidationService.formatSignedAmount(acct.getCurrBal()),
                acct.getCurrCycCredit(),
                AccountValidationService.formatSignedAmount(acct.getCurrCycCredit()),
                acct.getCurrCycDebit(),
                AccountValidationService.formatSignedAmount(acct.getCurrCycDebit()),
                safe(acct.getGroupId()),
                AccountValidationService.formatCustId(cust.getCustId()),
                AccountValidationService.formatSsn(cust.getSsn()),
                safe(cust.getDobYyyyMmDd()),
                cust.getFicoCreditScore(),
                safe(cust.getFirstName()),
                safe(cust.getMiddleName()),
                safe(cust.getLastName()),
                safe(cust.getAddrLine1()),
                safe(cust.getAddrLine2()),
                safe(cust.getAddrLine3()),
                safe(cust.getAddrStateCd()),
                safe(cust.getAddrZip()),
                safe(cust.getAddrCountryCd()),
                safe(cust.getPhoneNum1()),
                safe(cust.getPhoneNum2()),
                safe(cust.getGovtIssuedId()),
                safe(cust.getEftAccountId()),
                safe(cust.getPriCardHolderInd())
        );
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
