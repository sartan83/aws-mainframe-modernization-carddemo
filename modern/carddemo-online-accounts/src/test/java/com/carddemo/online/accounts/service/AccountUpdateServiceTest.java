package com.carddemo.online.accounts.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.DateValidationService;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.online.accounts.AccountTestFixtures;
import com.carddemo.online.accounts.dto.AccountSnapshot;
import com.carddemo.online.accounts.dto.AccountUpdateAction;
import com.carddemo.online.accounts.dto.AccountUpdateForm;
import com.carddemo.online.accounts.dto.AccountUpdateRequest;
import com.carddemo.online.accounts.validation.AccountValidationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountUpdateServiceTest {

    @Mock
    private CardXrefRepository cardXrefRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private CustomerRepository customerRepository;

    private AccountUpdateService service;

    @BeforeEach
    void setUp() {
        CardDemoClock clock = CardDemoClock.fixed(LocalDateTime.of(2026, 5, 10, 14, 30, 0), ZoneOffset.UTC);
        AccountValidationService validationService = new AccountValidationService(new DateValidationService(), clock);
        service = new AccountUpdateService(cardXrefRepository, accountRepository, customerRepository, validationService, clock);
    }

    private void stubFullLookup(AccountEntity acct, CustomerEntity cust) {
        when(cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(AccountTestFixtures.ACCT_ID))
                .thenReturn(Optional.of(AccountTestFixtures.sampleXref()));
        when(accountRepository.findById(AccountTestFixtures.ACCT_ID)).thenReturn(Optional.of(acct));
        when(customerRepository.findById(AccountTestFixtures.CUST_ID)).thenReturn(Optional.of(cust));
    }

    @Test
    void fullCoactupFlowFetchValidateConfirmAndSavePf5() {
        AccountEntity acct = AccountTestFixtures.sampleAccount();
        CustomerEntity cust = AccountTestFixtures.sampleCustomer();
        stubFullLookup(acct, cust);
        when(accountRepository.save(any(AccountEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(customerRepository.save(any(CustomerEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        CardDemoCommarea commarea = new CardDemoCommarea();

        // 1. Fetch
        ScreenResponse fetched = service.fetchAccount(AccountTestFixtures.ACCT_ID_STR, commarea);
        assertThat(fetched.getFields().get("action")).isEqualTo(AccountUpdateAction.SHOW_DETAILS.name());
        assertThat(fetched.getMessage()).isEqualTo(AccountUpdateService.MSG_SHOW_DETAILS);

        // 2. Validate unchanged -> No change detected
        AccountUpdateForm unchangedForm = (AccountUpdateForm) fetched.getFields().get("form");
        ScreenResponse noChange = service.validateChanges(unchangedForm, commarea);
        assertThat(noChange.getMessage()).isEqualTo(AccountUpdateService.MSG_NO_CHANGE);
        assertThat(noChange.getFields().get("canSave")).isEqualTo(false);

        // 3. Edit fields and validate -> CHANGES_OK_NOT_CONFIRMED
        unchangedForm.setCreditLimit("7500.00");
        unchangedForm.setFicoScore("780");
        unchangedForm.setAddrZip("10002");
        ScreenResponse validated = service.validateChanges(unchangedForm, commarea);
        assertThat(validated.getFields().get("action")).isEqualTo(AccountUpdateAction.CHANGES_OK_NOT_CONFIRMED.name());
        assertThat(validated.getMessage()).isEqualTo(AccountUpdateService.MSG_VALIDATED_CONFIRM);
        assertThat(validated.getFields().get("canSave")).isEqualTo(true);

        // 4. PF5 Save -> commits both acctdat and custdat
        ScreenResponse saved = service.confirmAndSave(commarea);
        assertThat(saved.getMessageSeverity()).isEqualTo(MessageSeverity.SUCCESS);
        assertThat(saved.getMessage()).isEqualTo(AccountUpdateService.MSG_COMMITTED);
        assertThat(saved.getFields().get("action")).isEqualTo(AccountUpdateAction.CHANGES_OKAYED_AND_DONE.name());
        assertThat(acct.getCreditLimit()).isEqualByComparingTo(new BigDecimal("7500.00"));
        assertThat(acct.getAddrZip()).isEqualTo("10002");
        assertThat(cust.getFicoCreditScore()).isEqualTo(780);
        assertThat(cust.getAddrZip()).isEqualTo("10002");
        verify(accountRepository).save(acct);
        verify(customerRepository).save(cust);
    }

    @Test
    void validateChangesReportsMultipleFieldErrors() {
        stubFullLookup(AccountTestFixtures.sampleAccount(), AccountTestFixtures.sampleCustomer());
        CardDemoCommarea commarea = new CardDemoCommarea();
        ScreenResponse fetched = service.fetchAccount(AccountTestFixtures.ACCT_ID_STR, commarea);

        AccountUpdateForm form = (AccountUpdateForm) fetched.getFields().get("form");
        form.setActiveStatus("Z");
        form.setSsn1("666");
        form.setFicoScore("250");
        form.setAddrState("CA"); // mismatch with NY zip 10001

        ScreenResponse invalid = service.validateChanges(form, commarea);
        assertThat(invalid.getMessageSeverity()).isEqualTo(MessageSeverity.ERROR);
        assertThat(invalid.getFields().get("action")).isEqualTo(AccountUpdateAction.CHANGES_NOT_OK.name());
        assertThat(invalid.getFieldErrors()).hasSizeGreaterThanOrEqualTo(4);
        assertThat(invalid.getFields().get("canSave")).isEqualTo(false);
    }

    @Test
    void confirmAndSaveDetectsOptimisticConcurrencyConflict() {
        AccountEntity initialAcct = AccountTestFixtures.sampleAccount();
        CustomerEntity initialCust = AccountTestFixtures.sampleCustomer();
        stubFullLookup(initialAcct, initialCust);

        CardDemoCommarea commarea = new CardDemoCommarea();
        ScreenResponse fetched = service.fetchAccount(AccountTestFixtures.ACCT_ID_STR, commarea);
        AccountUpdateForm form = (AccountUpdateForm) fetched.getFields().get("form");
        form.setCreditLimit("8000.00");
        service.validateChanges(form, commarea);

        // Simulate another user modifying creditLimit in DB before PF5 save
        AccountEntity modifiedInDb = AccountTestFixtures.sampleAccount();
        modifiedInDb.setCreditLimit(new BigDecimal("5500.00"));
        when(accountRepository.findById(AccountTestFixtures.ACCT_ID)).thenReturn(Optional.of(modifiedInDb));

        ScreenResponse conflict = service.confirmAndSave(commarea);
        assertThat(conflict.getMessageSeverity()).isEqualTo(MessageSeverity.ERROR);
        assertThat(conflict.getMessage()).isEqualTo(AccountUpdateService.MSG_CONCURRENT_CHANGE);
        assertThat(conflict.getFields().get("httpStatus")).isEqualTo(409);
        assertThat(conflict.getFields().get("conflict")).isEqualTo(true);
        assertThat(conflict.getFields().get("action")).isEqualTo(AccountUpdateAction.SHOW_DETAILS.name());
        verify(accountRepository, never()).save(any());
        verify(customerRepository, never()).save(any());
    }

    @Test
    void cancelChangesPf12ReloadsFreshDatabaseValues() {
        AccountEntity acct = AccountTestFixtures.sampleAccount();
        CustomerEntity cust = AccountTestFixtures.sampleCustomer();
        stubFullLookup(acct, cust);

        CardDemoCommarea commarea = new CardDemoCommarea();
        ScreenResponse fetched = service.fetchAccount(AccountTestFixtures.ACCT_ID_STR, commarea);
        AccountUpdateForm form = (AccountUpdateForm) fetched.getFields().get("form");
        form.setFirstName("Modified");
        service.validateChanges(form, commarea);

        ScreenResponse cancelled = service.cancelChanges(commarea);
        assertThat(cancelled.getFields().get("action")).isEqualTo(AccountUpdateAction.SHOW_DETAILS.name());
        AccountUpdateForm reloaded = (AccountUpdateForm) cancelled.getFields().get("form");
        assertThat(reloaded.getFirstName()).isEqualTo("Jane");
    }

    @Test
    void restUpdateChecksExpectedSnapshotAndCommitsAtomically() {
        AccountEntity acct = AccountTestFixtures.sampleAccount();
        CustomerEntity cust = AccountTestFixtures.sampleCustomer();
        stubFullLookup(acct, cust);
        when(accountRepository.save(any(AccountEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(customerRepository.save(any(CustomerEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        AccountUpdateRequest req = AccountTestFixtures.sampleUpdateRequest();
        req.setExpectedSnapshot(AccountSnapshot.fromEntities(acct, cust));

        ScreenResponse ok = service.updateAccountRest(AccountTestFixtures.ACCT_ID_STR, req, new CardDemoCommarea());
        assertThat(ok.getMessageSeverity()).isEqualTo(MessageSeverity.SUCCESS);
        assertThat(ok.getFields().get("httpStatus")).isEqualTo(200);
        assertThat(acct.getCreditLimit()).isEqualByComparingTo(new BigDecimal("6500.00"));
        assertThat(cust.getFicoCreditScore()).isEqualTo(760);
    }
}
