package com.carddemo.online.accounts.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.DateValidationService;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.online.accounts.AccountTestFixtures;
import com.carddemo.online.accounts.dto.AccountViewDto;
import com.carddemo.online.accounts.validation.AccountValidationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountViewServiceTest {

    @Mock
    private CardXrefRepository cardXrefRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private CustomerRepository customerRepository;

    private AccountViewService service;

    @BeforeEach
    void setUp() {
        CardDemoClock clock = CardDemoClock.fixed(LocalDateTime.of(2026, 5, 10, 14, 30, 0), ZoneOffset.UTC);
        AccountValidationService validationService = new AccountValidationService(new DateValidationService(), clock);
        service = new AccountViewService(cardXrefRepository, accountRepository, customerRepository, validationService, clock);
    }

    @Test
    void enterScreenWithoutAcctIdPromptsUser() {
        ScreenResponse response = service.enterScreen(new CardDemoCommarea());
        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.INFO);
        assertThat(response.getMessage()).isEqualTo(AccountViewService.PROMPT_MESSAGE);
        assertThat(response.getFields().get("tranId")).isEqualTo(CardDemoConstants.TRAN_ACCT_VIEW);
        verifyNoInteractions(cardXrefRepository, accountRepository, customerRepository);
    }

    @Test
    void lookupAccountSuccessPopulatesViewDtoAndCommarea() {
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleXref()));
        when(accountRepository.findById(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleAccount()));
        when(customerRepository.findById(AccountTestFixtures.CUST_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleCustomer()));

        CardDemoCommarea commarea = new CardDemoCommarea();
        ScreenResponse response = service.lookupAccount(AccountTestFixtures.ACCT_ID_STR, commarea);

        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.SUCCESS);
        assertThat(response.getMessage()).isEqualTo(AccountViewService.FOUND_MESSAGE);
        AccountViewDto dto = (AccountViewDto) response.getFields().get("account");
        assertThat(dto.acctId()).isEqualTo(AccountTestFixtures.ACCT_ID_STR);
        assertThat(dto.cardNum()).isEqualTo(AccountTestFixtures.CARD_NUM);
        assertThat(dto.ssnFormatted()).isEqualTo("123-45-6789");
        assertThat(dto.creditLimitFormatted()).isEqualTo("+5,000.00");
        assertThat(dto.firstName()).isEqualTo("Jane");
        assertThat(commarea.getAcctId()).isEqualTo(AccountTestFixtures.ACCT_ID_STR);
        assertThat(commarea.getCustId()).isEqualTo("100000001");
        assertThat(commarea.getCardNum()).isEqualTo(AccountTestFixtures.CARD_NUM);
    }

    @Test
    void lookupAccountReportsMissingXrefAccountAndCustomerInOrder() {
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.empty());
        ScreenResponse missingXref = service.lookupAccount(AccountTestFixtures.ACCT_ID_STR, new CardDemoCommarea());
        assertThat(missingXref.getMessageSeverity()).isEqualTo(MessageSeverity.ERROR);
        assertThat(missingXref.getMessage()).isEqualTo("Account:10000000001 not found in Cross ref file.");
        assertThat(missingXref.getFields().get("httpStatus")).isEqualTo(404);

        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleXref()));
        when(accountRepository.findById(AccountTestFixtures.ACCT_ID)).thenReturn(Optional.empty());
        ScreenResponse missingAcct = service.lookupAccount(AccountTestFixtures.ACCT_ID_STR, new CardDemoCommarea());
        assertThat(missingAcct.getMessage()).isEqualTo("Account:10000000001 not found in Acct Master file.");

        when(accountRepository.findById(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleAccount()));
        when(customerRepository.findById(AccountTestFixtures.CUST_ID)).thenReturn(Optional.empty());
        ScreenResponse missingCust = service.lookupAccount(AccountTestFixtures.ACCT_ID_STR, new CardDemoCommarea());
        assertThat(missingCust.getMessage()).isEqualTo("CustId:100000001 not found in customer master.");
    }

    @Test
    void lookupAccountRejectsInvalidAcctId() {
        ScreenResponse response = service.lookupAccount("00000000000", new CardDemoCommarea());
        assertThat(response.getMessageSeverity()).isEqualTo(MessageSeverity.ERROR);
        assertThat(response.getFields().get("httpStatus")).isEqualTo(400);
        assertThat(response.getFieldErrors()).hasSize(1);
        verifyNoInteractions(cardXrefRepository, accountRepository, customerRepository);
    }

    @Test
    void exitScreenTransitionsToMainMenu() {
        CardDemoCommarea commarea = new CardDemoCommarea();
        ScreenResponse response = service.exitScreen(commarea);
        assertThat(response.getNextScreen()).isEqualTo(CardDemoConstants.PGM_MAIN_MENU);
        assertThat(commarea.getToProgram()).isEqualTo(CardDemoConstants.PGM_MAIN_MENU);
    }
}
