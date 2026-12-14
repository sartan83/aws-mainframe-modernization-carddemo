package com.carddemo.online.accounts.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.online.accounts.dto.AccountSnapshot;
import com.carddemo.online.accounts.dto.AccountViewDto;
import com.carddemo.online.accounts.validation.AccountValidationService;
import com.carddemo.online.accounts.validation.AccountValidationService.FieldValidationResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Spring service porting {@code COACTVWC.cbl} (Account View, transaction {@code CAVW}).
 * Performs 11-digit account validation and 3-table lookup in exact COBOL order:
 * {@code cardxref} &rarr; {@code acctdat} &rarr; {@code custdat}.
 */
@Service
public class AccountViewService {

    public static final String SCREEN_NAME = "COACTVW";
    public static final String PROGRAM_NAME = "COACTVWC";
    public static final String PROMPT_MESSAGE = "Enter or update id of account to display";
    public static final String FOUND_MESSAGE = "Displaying details of given Account";

    private final CardXrefRepository cardXrefRepository;
    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final AccountValidationService validationService;
    private final CardDemoClock clock;

    public AccountViewService(
            CardXrefRepository cardXrefRepository,
            AccountRepository accountRepository,
            CustomerRepository customerRepository,
            AccountValidationService validationService,
            CardDemoClock clock) {
        this.cardXrefRepository = cardXrefRepository;
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.validationService = validationService;
        this.clock = clock;
    }

    /**
     * Handles initial screen entry (and automatic lookup if an account ID was passed in {@code commarea}).
     */
    @Transactional(readOnly = true)
    public ScreenResponse enterScreen(CardDemoCommarea commarea) {
        CardDemoCommarea ctx = commarea != null ? commarea : new CardDemoCommarea();
        ctx.setToTranId(CardDemoConstants.TRAN_ACCT_VIEW);
        ctx.setToProgram(PROGRAM_NAME);
        ctx.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        if (ctx.getAcctId() != null && !ctx.getAcctId().isBlank()) {
            return lookupAccount(ctx.getAcctId(), ctx);
        }

        return ScreenResponse.builder(SCREEN_NAME)
                .messageSeverity(MessageSeverity.INFO)
                .message(PROMPT_MESSAGE)
                .commarea(ctx)
                .field("tranId", CardDemoConstants.TRAN_ACCT_VIEW)
                .field("programName", PROGRAM_NAME)
                .field("title01", CardDemoConstants.TITLE_01_TRIMMED)
                .field("title02", CardDemoConstants.TITLE_02_TRIMMED)
                .field("currentDate", clock.formattedDateMmDdYy())
                .field("currentTime", clock.formattedTimeHhMmSs())
                .field("acctIdInput", "")
                .build();
    }

    /**
     * Validates the 11-digit account ID and looks up {@code cardxref} &rarr; {@code acctdat} &rarr; {@code custdat}.
     */
    @Transactional(readOnly = true)
    public ScreenResponse lookupAccount(String rawAcctId, CardDemoCommarea commarea) {
        CardDemoCommarea ctx = commarea != null ? commarea : new CardDemoCommarea();
        ctx.setToTranId(CardDemoConstants.TRAN_ACCT_VIEW);
        ctx.setToProgram(PROGRAM_NAME);
        ctx.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        String trimmedInput = AccountValidationService.safeTrim(rawAcctId);

        FieldValidationResult<Long> acctValidation = validationService.validateAccountIdForView(trimmedInput);
        if (!acctValidation.valid()) {
            return baseBuilder(ctx, trimmedInput)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(acctValidation.errorMessage())
                    .field("httpStatus", 400)
                    .fieldError("acctId", acctValidation.errorMessage(), acctValidation.errorCode())
                    .build();
        }

        Long acctId = acctValidation.value();
        String formattedAcctId = AccountValidationService.formatAcctId(acctId);

        // Step 1: 9200-GETCARDXREF-BYACCT
        Optional<CardXrefEntity> xrefOpt = cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(acctId);
        if (xrefOpt.isEmpty()) {
            String msg = "Account:" + formattedAcctId + " not found in Cross ref file.";
            return baseBuilder(ctx, formattedAcctId)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(msg)
                    .field("httpStatus", 404)
                    .fieldError("acctId", msg, "XREF_NOT_FOUND")
                    .build();
        }
        CardXrefEntity xref = xrefOpt.get();

        // Step 2: 9300-GETACCTDATA-BYACCT
        Optional<AccountEntity> acctOpt = accountRepository.findById(acctId);
        if (acctOpt.isEmpty()) {
            String msg = "Account:" + formattedAcctId + " not found in Acct Master file.";
            return baseBuilder(ctx, formattedAcctId)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(msg)
                    .field("httpStatus", 404)
                    .fieldError("acctId", msg, "ACCT_NOT_FOUND")
                    .build();
        }
        AccountEntity acct = acctOpt.get();

        // Step 3: 9400-GETCUSTDATA-BYCUST
        Optional<CustomerEntity> custOpt = customerRepository.findById(xref.getCustId());
        if (custOpt.isEmpty()) {
            String msg = "CustId:" + AccountValidationService.formatCustId(xref.getCustId())
                    + " not found in customer master.";
            return baseBuilder(ctx, formattedAcctId)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(msg)
                    .field("httpStatus", 404)
                    .fieldError("custId", msg, "CUST_NOT_FOUND")
                    .build();
        }
        CustomerEntity cust = custOpt.get();

        // Update COMMAREA with fetched context
        ctx.setAcctId(formattedAcctId);
        ctx.setAcctStatus(acct.getActiveStatus());
        ctx.setCardNum(xref.getCardNum());
        ctx.setCustId(AccountValidationService.formatCustId(cust.getCustId()));
        ctx.setCustFirstName(cust.getFirstName());
        ctx.setCustMiddleName(cust.getMiddleName());
        ctx.setCustLastName(cust.getLastName());

        AccountViewDto dto = AccountViewDto.from(xref, acct, cust);
        AccountSnapshot snapshot = AccountSnapshot.fromEntities(acct, cust);

        return baseBuilder(ctx, formattedAcctId)
                .messageSeverity(MessageSeverity.SUCCESS)
                .message(FOUND_MESSAGE)
                .field("httpStatus", 200)
                .field("account", dto)
                .field("snapshot", snapshot)
                .build();
    }

    /**
     * Handles PF3 exit back to the calling program (defaulting to Main Menu {@code COMEN01C}).
     */
    public ScreenResponse exitScreen(CardDemoCommarea commarea) {
        CardDemoCommarea ctx = commarea != null ? commarea : new CardDemoCommarea();
        String targetProgram = (ctx.getFromProgram() != null && !ctx.getFromProgram().isBlank()
                && !PROGRAM_NAME.equals(ctx.getFromProgram()))
                ? ctx.getFromProgram()
                : CardDemoConstants.PGM_MAIN_MENU;
        String targetTran = (ctx.getFromTranId() != null && !ctx.getFromTranId().isBlank()
                && !CardDemoConstants.TRAN_ACCT_VIEW.equals(ctx.getFromTranId()))
                ? ctx.getFromTranId()
                : CardDemoConstants.TRAN_MAIN_MENU;
        ctx.transitionTo(targetTran, targetProgram);
        return ScreenResponse.ok(targetProgram, ctx);
    }

    private ScreenResponse.Builder baseBuilder(CardDemoCommarea ctx, String acctIdInput) {
        return ScreenResponse.builder(SCREEN_NAME)
                .commarea(ctx)
                .field("tranId", CardDemoConstants.TRAN_ACCT_VIEW)
                .field("programName", PROGRAM_NAME)
                .field("title01", CardDemoConstants.TITLE_01_TRIMMED)
                .field("title02", CardDemoConstants.TITLE_02_TRIMMED)
                .field("currentDate", clock.formattedDateMmDdYy())
                .field("currentTime", clock.formattedTimeHhMmSs())
                .field("acctIdInput", acctIdInput);
    }
}
