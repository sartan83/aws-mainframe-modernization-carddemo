package com.carddemo.online.accounts.dto;

import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CustomerEntity;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable snapshot of fetched {@code acctdat} and {@code custdat} records mirroring
 * {@code COACTUPC.cbl} {@code ACUP-OLD-DETAILS}. Used both for change detection
 * ({@code 1205-COMPARE-OLD-NEW}) and optimistic concurrency verification before save
 * ({@code 9700-CHECK-CHANGE-IN-REC}).
 */
public record AccountSnapshot(
        Long acctId,
        String activeStatus,
        BigDecimal currBal,
        BigDecimal creditLimit,
        BigDecimal cashCreditLimit,
        String openDate,
        String expirationDate,
        String reissueDate,
        BigDecimal currCycCredit,
        BigDecimal currCycDebit,
        String groupId,
        Long custId,
        String firstName,
        String middleName,
        String lastName,
        String addrLine1,
        String addrLine2,
        String addrLine3,
        String addrState,
        String addrCountry,
        String addrZip,
        String phoneNum1,
        String phoneNum2,
        String ssn,
        String govtIssuedId,
        String dob,
        String eftAccountId,
        String priCardHolderInd,
        Integer ficoScore
) implements Serializable {

    private static final long serialVersionUID = 1L;

    public static AccountSnapshot fromEntities(AccountEntity acct, CustomerEntity cust) {
        return new AccountSnapshot(
                acct.getAcctId(),
                trim(acct.getActiveStatus()),
                acct.getCurrBal(),
                acct.getCreditLimit(),
                acct.getCashCreditLimit(),
                trim(acct.getOpenDate()),
                trim(acct.getExpirationDate()),
                trim(acct.getReissueDate()),
                acct.getCurrCycCredit(),
                acct.getCurrCycDebit(),
                trim(acct.getGroupId()),
                cust.getCustId(),
                trim(cust.getFirstName()),
                trim(cust.getMiddleName()),
                trim(cust.getLastName()),
                trim(cust.getAddrLine1()),
                trim(cust.getAddrLine2()),
                trim(cust.getAddrLine3()),
                trim(cust.getAddrStateCd()),
                trim(cust.getAddrCountryCd()),
                trim(cust.getAddrZip()),
                trim(cust.getPhoneNum1()),
                trim(cust.getPhoneNum2()),
                trim(cust.getSsn()),
                trim(cust.getGovtIssuedId()),
                trim(cust.getDobYyyyMmDd()),
                trim(cust.getEftAccountId()),
                trim(cust.getPriCardHolderInd()),
                cust.getFicoCreditScore()
        );
    }

    /**
     * Compares this snapshot against another snapshot using COBOL {@code 1205-COMPARE-OLD-NEW}
     * and {@code 9700-CHECK-CHANGE-IN-REC} semantics (case-insensitive trimmed strings,
     * numeric value equality via {@link BigDecimal#compareTo}).
     */
    public boolean matchesValues(AccountSnapshot other) {
        if (other == null) {
            return false;
        }
        return Objects.equals(this.acctId, other.acctId)
                && eqIgnoreCase(this.activeStatus, other.activeStatus)
                && eqAmount(this.currBal, other.currBal)
                && eqAmount(this.creditLimit, other.creditLimit)
                && eqAmount(this.cashCreditLimit, other.cashCreditLimit)
                && eqIgnoreCase(this.openDate, other.openDate)
                && eqIgnoreCase(this.expirationDate, other.expirationDate)
                && eqIgnoreCase(this.reissueDate, other.reissueDate)
                && eqAmount(this.currCycCredit, other.currCycCredit)
                && eqAmount(this.currCycDebit, other.currCycDebit)
                && eqIgnoreCase(this.groupId, other.groupId)
                && Objects.equals(this.custId, other.custId)
                && eqIgnoreCase(this.firstName, other.firstName)
                && eqIgnoreCase(this.middleName, other.middleName)
                && eqIgnoreCase(this.lastName, other.lastName)
                && eqIgnoreCase(this.addrLine1, other.addrLine1)
                && eqIgnoreCase(this.addrLine2, other.addrLine2)
                && eqIgnoreCase(this.addrLine3, other.addrLine3)
                && eqIgnoreCase(this.addrState, other.addrState)
                && eqIgnoreCase(this.addrCountry, other.addrCountry)
                && eqIgnoreCase(this.addrZip, other.addrZip)
                && eqIgnoreCase(this.phoneNum1, other.phoneNum1)
                && eqIgnoreCase(this.phoneNum2, other.phoneNum2)
                && eqIgnoreCase(this.ssn, other.ssn)
                && eqIgnoreCase(this.govtIssuedId, other.govtIssuedId)
                && eqIgnoreCase(this.dob, other.dob)
                && eqIgnoreCase(this.eftAccountId, other.eftAccountId)
                && eqIgnoreCase(this.priCardHolderInd, other.priCardHolderInd)
                && Objects.equals(this.ficoScore, other.ficoScore);
    }

    private static boolean eqIgnoreCase(String a, String b) {
        return trim(a).toUpperCase(Locale.ROOT).equals(trim(b).toUpperCase(Locale.ROOT));
    }

    private static boolean eqAmount(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.compareTo(b) == 0;
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
