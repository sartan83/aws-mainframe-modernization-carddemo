package com.carddemo.online.accounts.controller;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.DateValidationService;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.online.accounts.AccountTestFixtures;
import com.carddemo.online.accounts.service.AccountUpdateService;
import com.carddemo.online.accounts.service.AccountViewService;
import com.carddemo.online.accounts.validation.AccountValidationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AccountViewWebController.class, AccountUpdateWebController.class})
@Import({AccountViewService.class, AccountUpdateService.class, AccountValidationService.class, DateValidationService.class, CardDemoClock.class})
class AccountWebControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CardXrefRepository cardXrefRepository;
    @MockitoBean
    private AccountRepository accountRepository;
    @MockitoBean
    private CustomerRepository customerRepository;

    private void stubLookup(AccountEntity acct, CustomerEntity cust) {
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleXref()));
        when(accountRepository.findById(AccountTestFixtures.ACCT_ID)).thenReturn(Optional.of(acct));
        when(customerRepository.findById(AccountTestFixtures.CUST_ID)).thenReturn(Optional.of(cust));
    }

    @Test
    void coactvwRendersFullPageAndHtmxLookupFragment() throws Exception {
        mockMvc.perform(get("/ui/coactvw"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("View Account")))
                .andExpect(content().string(containsString(AccountViewService.PROMPT_MESSAGE)));

        stubLookup(AccountTestFixtures.sampleAccount(), AccountTestFixtures.sampleCustomer());

        mockMvc.perform(post("/ui/coactvw")
                        .header("HX-Request", "true")
                        .param("acctId", AccountTestFixtures.ACCT_ID_STR))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<!DOCTYPE html>"))))
                .andExpect(content().string(containsString("123-45-6789")))
                .andExpect(content().string(containsString("+5,000.00")));
    }

    @Test
    void coactupEndToEndFetchValidateSaveAndCancelFlows() throws Exception {
        AccountEntity acct = AccountTestFixtures.sampleAccount();
        CustomerEntity cust = AccountTestFixtures.sampleCustomer();
        stubLookup(acct, cust);
        when(accountRepository.save(any(AccountEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(customerRepository.save(any(CustomerEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        MockHttpSession session = new MockHttpSession();

        // Initial GET
        mockMvc.perform(get("/ui/coactup").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Update Account")));

        // Fetch account
        mockMvc.perform(post("/ui/coactup/fetch").session(session)
                        .param("acctId", AccountTestFixtures.ACCT_ID_STR))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(AccountUpdateService.MSG_SHOW_DETAILS)));

        // Validate updated creditLimit -> enables F5=Save
        mockMvc.perform(post("/ui/coactup/validate").session(session)
                        .param("acctId", AccountTestFixtures.ACCT_ID_STR)
                        .param("custId", "100000001")
                        .param("activeStatus", "Y")
                        .param("creditLimit", "6000.00")
                        .param("cashCreditLimit", "1000.00")
                        .param("currBal", "1250.50")
                        .param("currCycCredit", "200.00")
                        .param("currCycDebit", "450.25")
                        .param("openYear", "2020").param("openMonth", "03").param("openDay", "15")
                        .param("expYear", "2028").param("expMonth", "03").param("expDay", "31")
                        .param("reissueYear", "2024").param("reissueMonth", "03").param("reissueDay", "01")
                        .param("groupId", "A000000001")
                        .param("ssn1", "123").param("ssn2", "45").param("ssn3", "6789")
                        .param("dobYear", "1985").param("dobMonth", "07").param("dobDay", "20")
                        .param("ficoScore", "740")
                        .param("firstName", "Jane").param("middleName", "Marie").param("lastName", "Doe")
                        .param("addrLine1", "123 Main Street").param("addrLine2", "Apt 4B").param("addrLine3", "New York")
                        .param("addrState", "NY").param("addrZip", "10001").param("addrCountry", "USA")
                        .param("phone1A", "212").param("phone1B", "555").param("phone1C", "0199")
                        .param("phone2A", "646").param("phone2B", "555").param("phone2C", "0144")
                        .param("govtIssuedId", "DL99887766")
                        .param("eftAccountId", "1234567890")
                        .param("priCardHolderInd", "Y"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("F5=Save")))
                .andExpect(content().string(containsString(AccountUpdateService.MSG_VALIDATED_CONFIRM)));

        // PF5 Save
        mockMvc.perform(post("/ui/coactup/save").session(session)
                        .header("HX-Request", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(AccountUpdateService.MSG_COMMITTED)));

        // PF12 Cancel
        mockMvc.perform(post("/ui/coactup/cancel").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(AccountUpdateService.MSG_SHOW_DETAILS)));

        // PF3 Exit
        mockMvc.perform(post("/ui/coactup/exit").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/comen01"));
    }
}
