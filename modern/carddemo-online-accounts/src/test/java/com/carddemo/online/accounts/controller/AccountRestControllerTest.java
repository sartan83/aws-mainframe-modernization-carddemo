package com.carddemo.online.accounts.controller;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.DateValidationService;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.online.accounts.AccountTestFixtures;
import com.carddemo.online.accounts.dto.AccountSnapshot;
import com.carddemo.online.accounts.dto.AccountUpdateRequest;
import com.carddemo.online.accounts.service.AccountUpdateService;
import com.carddemo.online.accounts.service.AccountViewService;
import com.carddemo.online.accounts.validation.AccountValidationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountRestController.class)
@Import({AccountViewService.class, AccountUpdateService.class, AccountValidationService.class, DateValidationService.class, CardDemoClock.class})
class AccountRestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CardXrefRepository cardXrefRepository;
    @MockitoBean
    private AccountRepository accountRepository;
    @MockitoBean
    private CustomerRepository customerRepository;

    @Test
    void getAccountReturns200WithAccountAndCustomerDetails() throws Exception {
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleXref()));
        when(accountRepository.findById(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleAccount()));
        when(customerRepository.findById(AccountTestFixtures.CUST_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleCustomer()));

        mockMvc.perform(get("/api/accounts/{acctId}", AccountTestFixtures.ACCT_ID_STR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messageSeverity").value("SUCCESS"))
                .andExpect(jsonPath("$.fields.account.acctId").value(AccountTestFixtures.ACCT_ID_STR))
                .andExpect(jsonPath("$.fields.account.firstName").value("Jane"))
                .andExpect(jsonPath("$.fields.account.ssnFormatted").value("123-45-6789"));
    }

    @Test
    void getAccountReturns400ForInvalidIdAnd404WhenMissing() throws Exception {
        mockMvc.perform(get("/api/accounts/{acctId}", "00000000000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.messageSeverity").value("ERROR"));

        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.empty());
        mockMvc.perform(get("/api/accounts/{acctId}", AccountTestFixtures.ACCT_ID_STR))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account:10000000001 not found in Cross ref file."));
    }

    @Test
    void putAccountUpdatesValidRequestReturns200() throws Exception {
        AccountEntity acct = AccountTestFixtures.sampleAccount();
        CustomerEntity cust = AccountTestFixtures.sampleCustomer();
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleXref()));
        when(accountRepository.findById(AccountTestFixtures.ACCT_ID)).thenReturn(Optional.of(acct));
        when(customerRepository.findById(AccountTestFixtures.CUST_ID)).thenReturn(Optional.of(cust));
        when(accountRepository.save(any(AccountEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(customerRepository.save(any(CustomerEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        AccountUpdateRequest req = AccountTestFixtures.sampleUpdateRequest();
        req.setExpectedSnapshot(AccountSnapshot.fromEntities(acct, cust));

        mockMvc.perform(put("/api/accounts/{acctId}", AccountTestFixtures.ACCT_ID_STR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messageSeverity").value("SUCCESS"))
                .andExpect(jsonPath("$.message").value(AccountUpdateService.MSG_COMMITTED))
                .andExpect(jsonPath("$.fields.account.creditLimit").value(6500.00))
                .andExpect(jsonPath("$.fields.account.ficoScore").value(760));
    }

    @Test
    void putAccountReturns409OnOptimisticConcurrencyConflict() throws Exception {
        AccountEntity liveAcct = AccountTestFixtures.sampleAccount();
        CustomerEntity liveCust = AccountTestFixtures.sampleCustomer();
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleXref()));
        when(accountRepository.findById(AccountTestFixtures.ACCT_ID)).thenReturn(Optional.of(liveAcct));
        when(customerRepository.findById(AccountTestFixtures.CUST_ID)).thenReturn(Optional.of(liveCust));

        AccountEntity staleAcct = AccountTestFixtures.sampleAccount();
        staleAcct.setCreditLimit(new BigDecimal("4000.00"));
        AccountUpdateRequest req = AccountTestFixtures.sampleUpdateRequest();
        req.setExpectedSnapshot(AccountSnapshot.fromEntities(staleAcct, liveCust));

        mockMvc.perform(put("/api/accounts/{acctId}", AccountTestFixtures.ACCT_ID_STR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(AccountUpdateService.MSG_CONCURRENT_CHANGE));
    }

    @Test
    void putAccountReturns400OnValidationFailure() throws Exception {
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleXref()));
        when(accountRepository.findById(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleAccount()));
        when(customerRepository.findById(AccountTestFixtures.CUST_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleCustomer()));

        AccountUpdateRequest req = AccountTestFixtures.sampleUpdateRequest();
        req.setSsn("666-45-6789");
        req.setFicoScore("999");

        mockMvc.perform(put("/api/accounts/{acctId}", AccountTestFixtures.ACCT_ID_STR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.messageSeverity").value("ERROR"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(2));
    }
}
