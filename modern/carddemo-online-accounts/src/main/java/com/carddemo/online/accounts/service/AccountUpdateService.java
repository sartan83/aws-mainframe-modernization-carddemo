package com.carddemo.online.accounts.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenFieldError;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.CustomerRepository;
import com.carddemo.online.accounts.dto.AccountSnapshot;
import com.carddemo.online.accounts.dto.AccountUpdateAction;
import com.carddemo.online.accounts.dto.AccountUpdateForm;
import com.carddemo.online.accounts.dto.AccountUpdateRequest;
import com.carddemo.online.accounts.dto.AccountViewDto;
import com.carddemo.online.accounts.validation.AccountValidationService;
import com.carddemo.online.accounts.validation.AccountValidationService.FieldValidationResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Spring service porting {@code COACTUPC.cbl} (Account Update, transaction {@code CAUP}).
 * Implements the full COBOL state machine:
 * <ul>
 *   <li>Account lookup ({@code cardxref} &rarr; {@code acctdat} &rarr; {@code custdat})</li>
 *   <li>Full COBOL field validation and cross-field state/ZIP verification</li>
 *   <li>Change detection ({@code 1205-COMPARE-OLD-NEW})</li>
 *   <li>Confirmation state &amp; PF5 transactional save with optimistic concurrency check ({@code 9700-CHECK-CHANGE-IN-REC})</li>
 *   <li>PF12 cancel/reset reloading original records from database</li>
 * </ul>
 */
@Service
public class AccountUpdateService {

    public static final String SCREEN_NAME = "COACTUP";
    public static final String PROGRAM_NAME = "COACTUPC";

    public static final String KEY_ACTION = "COACTUP_ACTION";
    public static final String KEY_OLD_SNAPSHOT = "COACTUP_OLD_SNAPSHOT";
    public static final String KEY_VALIDATED_SNAPSHOT = "COACTUP_VALIDATED_SNAPSHOT";
    public static final String KEY_FORM = "COACTUP_FORM";

    public static final String MSG_PROMPT = "Enter or update id of account to update";
    public static final String MSG_SHOW_DETAILS = "Update account details presented above.";
    public static final String MSG_NO_CHANGE = "No change detected with respect to values fetched.";
    public static final String MSG_VALIDATED_CONFIRM = "Changes validated.Press F5 to save";
    public static final String MSG_COMMITTED = "Changes committed to database";
    public static final String MSG_CONCURRENT_CHANGE = "Record changed by some one else. Please review";
    public static final String MSG_SAVE_FAILED = "Update of record failed";

    private final CardXrefRepository cardXrefRepository;
    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final AccountValidationService validationService;
    private final CardDemoClock clock;

    public AccountUpdateService(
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
     * Initial screen entry ({@code COACTUPC} {@code ACUP-DETAILS-NOT-FETCHED}).
     */
    @Transactional(readOnly = true)
    public ScreenResponse enterScreen(CardDemoCommarea commarea) {
        CardDemoCommarea ctx = commarea != null ? commarea : new CardDemoCommarea();
        ctx.setToTranId(CardDemoConstants.TRAN_ACCT_UPDATE);
        ctx.setToProgram(PROGRAM_NAME);
        ctx.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        clearUpdateState(ctx);
        ctx.putScreenData(KEY_ACTION, AccountUpdateAction.DETAILS_NOT_FETCHED);

        return baseBuilder(ctx, AccountUpdateAction.DETAILS_NOT_FETCHED, new AccountUpdateForm())
                .messageSeverity(MessageSeverity.INFO)
                .message(MSG_PROMPT)
                .field("httpStatus", 200)
                .build();
    }

    /**
     * Fetches account and customer records by 11-digit account ID ({@code 9000-READ-ACCT}).
     */
    @Transactional(readOnly = true)
    public ScreenResponse fetchAccount(String rawAcctId, CardDemoCommarea commarea) {
        CardDemoCommarea ctx = commarea != null ? commarea : new CardDemoCommarea();
        ctx.setToTranId(CardDemoConstants.TRAN_ACCT_UPDATE);
        ctx.setToProgram(PROGRAM_NAME);
        ctx.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        String trimmedInput = AccountValidationService.safeTrim(rawAcctId);
        FieldValidationResult<Long> acctValidation = validationService.validateAccountIdForUpdate(trimmedInput);
        if (!acctValidation.valid()) {
            clearUpdateState(ctx);
            ctx.putScreenData(KEY_ACTION, AccountUpdateAction.DETAILS_NOT_FETCHED);
            AccountUpdateForm emptyForm = new AccountUpdateForm();
            emptyForm.setAcctId(trimmedInput);
            return baseBuilder(ctx, AccountUpdateAction.DETAILS_NOT_FETCHED, emptyForm)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(acctValidation.errorMessage())
                    .field("httpStatus", 400)
                    .fieldError("acctId", acctValidation.errorMessage(), acctValidation.errorCode())
                    .build();
        }

        LookupOutcome lookup = lookupEntities(acctValidation.value());
        if (!lookup.found()) {
            clearUpdateState(ctx);
            ctx.putScreenData(KEY_ACTION, AccountUpdateAction.DETAILS_NOT_FETCHED);
            AccountUpdateForm emptyForm = new AccountUpdateForm();
            emptyForm.setAcctId(AccountValidationService.formatAcctId(acctValidation.value()));
            return baseBuilder(ctx, AccountUpdateAction.DETAILS_NOT_FETCHED, emptyForm)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(lookup.errorMessage())
                    .field("httpStatus", 404)
                    .fieldError(lookup.errorField(), lookup.errorMessage(), lookup.errorCode())
                    .build();
        }

        AccountSnapshot snapshot = AccountSnapshot.fromEntities(lookup.account(), lookup.customer());
        AccountUpdateForm form = AccountUpdateForm.fromEntities(lookup.account(), lookup.customer());

        updateCommareaContext(ctx, lookup.xref(), lookup.account(), lookup.customer());
        ctx.putScreenData(KEY_ACTION, AccountUpdateAction.SHOW_DETAILS);
        ctx.putScreenData(KEY_OLD_SNAPSHOT, snapshot);
        ctx.putScreenData(KEY_VALIDATED_SNAPSHOT, null);
        ctx.putScreenData(KEY_FORM, form);

        return baseBuilder(ctx, AccountUpdateAction.SHOW_DETAILS, form)
                .messageSeverity(MessageSeverity.INFO)
                .message(MSG_SHOW_DETAILS)
                .field("httpStatus", 200)
                .field("snapshot", snapshot)
                .build();
    }

    /**
     * Validates user edits and performs change detection ({@code 1200-EDIT-MAP-INPUTS} + {@code 1205-COMPARE-OLD-NEW}).
     * Transitions to {@link AccountUpdateAction#CHANGES_OK_NOT_CONFIRMED} when valid changes are present.
     */
    @Transactional(readOnly = true)
    public ScreenResponse validateChanges(AccountUpdateForm form, CardDemoCommarea commarea) {
        CardDemoCommarea ctx = commarea != null ? commarea : new CardDemoCommarea();
        AccountSnapshot oldSnapshot = (AccountSnapshot) ctx.getScreenData().get(KEY_OLD_SNAPSHOT);

        if (oldSnapshot == null) {
            return fetchAccount(form != null ? form.getAcctId() : "", ctx);
        }

        // If user entered a different Account ID, treat it as a fresh lookup (matching COACTUPC behavior)
        String submittedAcctId = AccountValidationService.safeTrim(form.getAcctId());
        String currentAcctId = AccountValidationService.formatAcctId(oldSnapshot.acctId());
        if (!submittedAcctId.isEmpty() && !submittedAcctId.equals(currentAcctId)) {
            return fetchAccount(submittedAcctId, ctx);
        }

        form.setAcctId(currentAcctId);
        form.setCustId(AccountValidationService.formatCustId(oldSnapshot.custId()));

        ValidationOutcome outcome = validateFormFields(form, oldSnapshot.acctId(), oldSnapshot.custId());
        if (!outcome.errors().isEmpty()) {
            ctx.putScreenData(KEY_ACTION, AccountUpdateAction.CHANGES_NOT_OK);
            ctx.putScreenData(KEY_VALIDATED_SNAPSHOT, null);
            ctx.putScreenData(KEY_FORM, form);

            ScreenResponse.Builder builder = baseBuilder(ctx, AccountUpdateAction.CHANGES_NOT_OK, form)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(AccountValidationService.firstErrorMessage(outcome.errors()))
                    .field("httpStatus", 400)
                    .field("snapshot", oldSnapshot);
            outcome.errors().forEach(builder::fieldError);
            return builder.build();
        }

        // 1205-COMPARE-OLD-NEW: detect if nothing changed with respect to fetched values
        if (oldSnapshot.matchesValues(outcome.validatedSnapshot())) {
            ctx.putScreenData(KEY_ACTION, AccountUpdateAction.SHOW_DETAILS);
            ctx.putScreenData(KEY_VALIDATED_SNAPSHOT, null);
            ctx.putScreenData(KEY_FORM, form);

            return baseBuilder(ctx, AccountUpdateAction.SHOW_DETAILS, form)
                    .messageSeverity(MessageSeverity.INFO)
                    .message(MSG_NO_CHANGE)
                    .field("httpStatus", 400)
                    .field("noChange", true)
                    .field("snapshot", oldSnapshot)
                    .build();
        }

        // Changes are valid and ready for PF5 confirmation
        ctx.putScreenData(KEY_ACTION, AccountUpdateAction.CHANGES_OK_NOT_CONFIRMED);
        ctx.putScreenData(KEY_VALIDATED_SNAPSHOT, outcome.validatedSnapshot());
        ctx.putScreenData(KEY_FORM, form);

        return baseBuilder(ctx, AccountUpdateAction.CHANGES_OK_NOT_CONFIRMED, form)
                .messageSeverity(MessageSeverity.INFO)
                .message(MSG_VALIDATED_CONFIRM)
                .field("httpStatus", 200)
                .field("snapshot", oldSnapshot)
                .build();
    }

    /**
     * Handles PF5 Save ({@code 9600-WRITE-PROCESSING} + {@code 9700-CHECK-CHANGE-IN-REC}).
     * Performs optimistic concurrency check against the live database records before committing
     * both {@code acctdat} and {@code custdat} atomically within a single transaction.
     */
    @Transactional
    public ScreenResponse confirmAndSave(CardDemoCommarea commarea) {
        CardDemoCommarea ctx = commarea != null ? commarea : new CardDemoCommarea();
        AccountUpdateAction action = (AccountUpdateAction) ctx.getScreenData().get(KEY_ACTION);
        AccountSnapshot oldSnapshot = (AccountSnapshot) ctx.getScreenData().get(KEY_OLD_SNAPSHOT);
        AccountSnapshot validatedSnapshot = (AccountSnapshot) ctx.getScreenData().get(KEY_VALIDATED_SNAPSHOT);
        AccountUpdateForm currentForm = (AccountUpdateForm) ctx.getScreenData().get(KEY_FORM);

        if (action != AccountUpdateAction.CHANGES_OK_NOT_CONFIRMED
                || oldSnapshot == null
                || validatedSnapshot == null) {
            AccountUpdateForm fallbackForm = currentForm != null ? currentForm : new AccountUpdateForm();
            AccountUpdateAction effectiveAction = action != null ? action : AccountUpdateAction.DETAILS_NOT_FETCHED;
            return baseBuilder(ctx, effectiveAction, fallbackForm)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message("No validated changes pending confirmation.")
                    .field("httpStatus", 400)
                    .build();
        }

        return applyWithConcurrencyCheck(oldSnapshot, validatedSnapshot, ctx);
    }

    /**
     * Handles PF12 Cancel/Reset ({@code COACTUPC} {@code ACUP-SHOW-DETAILS} reload).
     * Re-reads the original account and customer records from the database, discarding any unconfirmed edits.
     */
    @Transactional(readOnly = true)
    public ScreenResponse cancelChanges(CardDemoCommarea commarea) {
        CardDemoCommarea ctx = commarea != null ? commarea : new CardDemoCommarea();
        AccountSnapshot oldSnapshot = (AccountSnapshot) ctx.getScreenData().get(KEY_OLD_SNAPSHOT);
        if (oldSnapshot == null) {
            return enterScreen(ctx);
        }
        return fetchAccount(AccountValidationService.formatAcctId(oldSnapshot.acctId()), ctx);
    }

    /**
     * Handles PF3 exit back to calling screen (default Main Menu {@code COMEN01C}).
     */
    public ScreenResponse exitScreen(CardDemoCommarea commarea) {
        CardDemoCommarea ctx = commarea != null ? commarea : new CardDemoCommarea();
        clearUpdateState(ctx);
        String targetProgram = (ctx.getFromProgram() != null && !ctx.getFromProgram().isBlank()
                && !PROGRAM_NAME.equals(ctx.getFromProgram()))
                ? ctx.getFromProgram()
                : CardDemoConstants.PGM_MAIN_MENU;
        String targetTran = (ctx.getFromTranId() != null && !ctx.getFromTranId().isBlank()
                && !CardDemoConstants.TRAN_ACCT_UPDATE.equals(ctx.getFromTranId()))
                ? ctx.getFromTranId()
                : CardDemoConstants.TRAN_MAIN_MENU;
        ctx.transitionTo(targetTran, targetProgram);
        return ScreenResponse.ok(targetProgram, ctx);
    }

    /**
     * Direct REST update supporting {@code PUT /api/accounts/{acctId}}.
     * Runs the exact same COBOL lookup, optimistic concurrency check (when {@code expectedSnapshot} is supplied),
     * field validation, change detection, and atomic transactional update of {@code acctdat} and {@code custdat}.
     */
    @Transactional
    public ScreenResponse updateAccountRest(
            String rawAcctId,
            AccountUpdateRequest request,
            CardDemoCommarea commarea) {
        CardDemoCommarea ctx = commarea != null ? commarea : new CardDemoCommarea();
        ctx.setToTranId(CardDemoConstants.TRAN_ACCT_UPDATE);
        ctx.setToProgram(PROGRAM_NAME);
        ctx.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        FieldValidationResult<Long> acctValidation = validationService.validateAccountIdForUpdate(rawAcctId);
        if (!acctValidation.valid()) {
            return baseBuilder(ctx, AccountUpdateAction.DETAILS_NOT_FETCHED, new AccountUpdateForm())
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(acctValidation.errorMessage())
                    .field("httpStatus", 400)
                    .fieldError("acctId", acctValidation.errorMessage(), acctValidation.errorCode())
                    .build();
        }

        LookupOutcome lookup = lookupEntities(acctValidation.value());
        if (!lookup.found()) {
            return baseBuilder(ctx, AccountUpdateAction.DETAILS_NOT_FETCHED, new AccountUpdateForm())
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(lookup.errorMessage())
                    .field("httpStatus", 404)
                    .fieldError(lookup.errorField(), lookup.errorMessage(), lookup.errorCode())
                    .build();
        }

        AccountSnapshot currentDbSnapshot = AccountSnapshot.fromEntities(lookup.account(), lookup.customer());
        AccountSnapshot expectedSnapshot = request.getExpectedSnapshot() != null
                ? request.getExpectedSnapshot()
                : currentDbSnapshot;

        // Optimistic concurrency check if caller supplied expectedSnapshot
        if (!expectedSnapshot.matchesValues(currentDbSnapshot)) {
            AccountUpdateForm freshForm = AccountUpdateForm.fromEntities(lookup.account(), lookup.customer());
            return baseBuilder(ctx, AccountUpdateAction.SHOW_DETAILS, freshForm)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(MSG_CONCURRENT_CHANGE)
                    .field("httpStatus", 409)
                    .field("conflict", true)
                    .field("account", AccountViewDto.from(lookup.xref(), lookup.account(), lookup.customer()))
                    .field("snapshot", currentDbSnapshot)
                    .build();
        }

        String formattedAcctId = AccountValidationService.formatAcctId(lookup.account().getAcctId());
        String formattedCustId = AccountValidationService.formatCustId(lookup.customer().getCustId());
        AccountUpdateForm form = request.toForm(formattedAcctId, formattedCustId);

        ValidationOutcome outcome = validateFormFields(form, lookup.account().getAcctId(), lookup.customer().getCustId());
        if (!outcome.errors().isEmpty()) {
            ScreenResponse.Builder builder = baseBuilder(ctx, AccountUpdateAction.CHANGES_NOT_OK, form)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(AccountValidationService.firstErrorMessage(outcome.errors()))
                    .field("httpStatus", 400)
                    .field("snapshot", currentDbSnapshot);
            outcome.errors().forEach(builder::fieldError);
            return builder.build();
        }

        if (currentDbSnapshot.matchesValues(outcome.validatedSnapshot())) {
            return baseBuilder(ctx, AccountUpdateAction.SHOW_DETAILS, form)
                    .messageSeverity(MessageSeverity.INFO)
                    .message(MSG_NO_CHANGE)
                    .field("httpStatus", 400)
                    .field("noChange", true)
                    .field("account", AccountViewDto.from(lookup.xref(), lookup.account(), lookup.customer()))
                    .field("snapshot", currentDbSnapshot)
                    .build();
        }

        applySnapshotToEntities(outcome.validatedSnapshot(), lookup.account(), lookup.customer());
        AccountEntity savedAcct = accountRepository.save(lookup.account());
        CustomerEntity savedCust = customerRepository.save(lookup.customer());

        AccountSnapshot savedSnapshot = AccountSnapshot.fromEntities(savedAcct, savedCust);
        AccountUpdateForm savedForm = AccountUpdateForm.fromEntities(savedAcct, savedCust);
        updateCommareaContext(ctx, lookup.xref(), savedAcct, savedCust);

        return baseBuilder(ctx, AccountUpdateAction.CHANGES_OKAYED_AND_DONE, savedForm)
                .messageSeverity(MessageSeverity.SUCCESS)
                .message(MSG_COMMITTED)
                .field("httpStatus", 200)
                .field("account", AccountViewDto.from(lookup.xref(), savedAcct, savedCust))
                .field("snapshot", savedSnapshot)
                .build();
    }

    private ScreenResponse applyWithConcurrencyCheck(
            AccountSnapshot oldSnapshot,
            AccountSnapshot validatedSnapshot,
            CardDemoCommarea ctx) {
        Optional<AccountEntity> acctOpt = accountRepository.findById(oldSnapshot.acctId());
        Optional<CustomerEntity> custOpt = customerRepository.findById(oldSnapshot.custId());

        if (acctOpt.isEmpty() || custOpt.isEmpty()) {
            ctx.putScreenData(KEY_ACTION, AccountUpdateAction.CHANGES_FAILED);
            return baseBuilder(ctx, AccountUpdateAction.CHANGES_FAILED, new AccountUpdateForm())
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(MSG_SAVE_FAILED)
                    .field("httpStatus", 404)
                    .build();
        }

        AccountEntity currentAcct = acctOpt.get();
        CustomerEntity currentCust = custOpt.get();
        AccountSnapshot currentDbSnapshot = AccountSnapshot.fromEntities(currentAcct, currentCust);

        // 9700-CHECK-CHANGE-IN-REC: optimistic concurrency verification
        if (!oldSnapshot.matchesValues(currentDbSnapshot)) {
            AccountUpdateForm freshForm = AccountUpdateForm.fromEntities(currentAcct, currentCust);
            ctx.putScreenData(KEY_ACTION, AccountUpdateAction.SHOW_DETAILS);
            ctx.putScreenData(KEY_OLD_SNAPSHOT, currentDbSnapshot);
            ctx.putScreenData(KEY_VALIDATED_SNAPSHOT, null);
            ctx.putScreenData(KEY_FORM, freshForm);

            return baseBuilder(ctx, AccountUpdateAction.SHOW_DETAILS, freshForm)
                    .messageSeverity(MessageSeverity.ERROR)
                    .message(MSG_CONCURRENT_CHANGE)
                    .field("httpStatus", 409)
                    .field("conflict", true)
                    .field("snapshot", currentDbSnapshot)
                    .build();
        }

        applySnapshotToEntities(validatedSnapshot, currentAcct, currentCust);
        AccountEntity savedAcct = accountRepository.save(currentAcct);
        CustomerEntity savedCust = customerRepository.save(currentCust);

        AccountSnapshot savedSnapshot = AccountSnapshot.fromEntities(savedAcct, savedCust);
        AccountUpdateForm savedForm = AccountUpdateForm.fromEntities(savedAcct, savedCust);
        Optional<CardXrefEntity> xrefOpt = cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(savedAcct.getAcctId());
        updateCommareaContext(ctx, xrefOpt.orElse(null), savedAcct, savedCust);

        ctx.putScreenData(KEY_ACTION, AccountUpdateAction.CHANGES_OKAYED_AND_DONE);
        ctx.putScreenData(KEY_OLD_SNAPSHOT, savedSnapshot);
        ctx.putScreenData(KEY_VALIDATED_SNAPSHOT, null);
        ctx.putScreenData(KEY_FORM, savedForm);

        return baseBuilder(ctx, AccountUpdateAction.CHANGES_OKAYED_AND_DONE, savedForm)
                .messageSeverity(MessageSeverity.SUCCESS)
                .message(MSG_COMMITTED)
                .field("httpStatus", 200)
                .field("snapshot", savedSnapshot)
                .build();
    }

    /**
     * Runs all COBOL edit paragraphs from {@code COACTUPC.cbl} {@code 1200-EDIT-MAP-INPUTS}
     * in exact top-to-bottom order.
     */
    ValidationOutcome validateFormFields(AccountUpdateForm form, Long acctId, Long custId) {
        List<ScreenFieldError> errors = new ArrayList<>();

        // Account edits
        FieldValidationResult<String> activeStatus = validationService.validateYesNo(form.getActiveStatus(), "Account Status");
        activeStatus.toFieldError("activeStatus").ifPresent(errors::add);

        FieldValidationResult<BigDecimal> creditLimit = validationService.validateSignedAmount(form.getCreditLimit(), "Credit Limit");
        creditLimit.toFieldError("creditLimit").ifPresent(errors::add);

        FieldValidationResult<BigDecimal> cashCreditLimit = validationService.validateSignedAmount(form.getCashCreditLimit(), "Cash Credit Limit");
        cashCreditLimit.toFieldError("cashCreditLimit").ifPresent(errors::add);

        FieldValidationResult<BigDecimal> currBal = validationService.validateSignedAmount(form.getCurrBal(), "Current Balance");
        currBal.toFieldError("currBal").ifPresent(errors::add);

        FieldValidationResult<BigDecimal> currCycCredit = validationService.validateSignedAmount(form.getCurrCycCredit(), "Current Cycle Credit Limit");
        currCycCredit.toFieldError("currCycCredit").ifPresent(errors::add);

        FieldValidationResult<BigDecimal> currCycDebit = validationService.validateSignedAmount(form.getCurrCycDebit(), "Current Cycle Debit Limit");
        currCycDebit.toFieldError("currCycDebit").ifPresent(errors::add);

        FieldValidationResult<LocalDate> openDate = validationService.validateDateParts(
                form.getOpenYear(), form.getOpenMonth(), form.getOpenDay(), "Open Date", false);
        openDate.toFieldError("openDate").ifPresent(errors::add);

        FieldValidationResult<LocalDate> expDate = validationService.validateDateParts(
                form.getExpYear(), form.getExpMonth(), form.getExpDay(), "Expiry Date", false);
        expDate.toFieldError("expirationDate").ifPresent(errors::add);

        FieldValidationResult<LocalDate> reissueDate = validationService.validateDateParts(
                form.getReissueYear(), form.getReissueMonth(), form.getReissueDay(), "Reissue Date", false);
        reissueDate.toFieldError("reissueDate").ifPresent(errors::add);

        FieldValidationResult<String> groupId = validationService.validateOptionalText(form.getGroupId(), "Account Group", 10);
        groupId.toFieldError("groupId").ifPresent(errors::add);

        // Customer edits
        FieldValidationResult<String> ssn = validationService.validateSsn(form.getSsn1(), form.getSsn2(), form.getSsn3());
        ssn.toFieldError("ssn").ifPresent(errors::add);

        FieldValidationResult<LocalDate> dob = validationService.validateDateParts(
                form.getDobYear(), form.getDobMonth(), form.getDobDay(), "Date of Birth", true);
        dob.toFieldError("dob").ifPresent(errors::add);

        FieldValidationResult<Integer> fico = validationService.validateFicoScore(form.getFicoScore());
        fico.toFieldError("ficoScore").ifPresent(errors::add);

        FieldValidationResult<String> firstName = validationService.validateAlphaRequired(form.getFirstName(), "First Name", 25);
        firstName.toFieldError("firstName").ifPresent(errors::add);

        FieldValidationResult<String> middleName = validationService.validateAlphaOptional(form.getMiddleName(), "Middle Name", 25);
        middleName.toFieldError("middleName").ifPresent(errors::add);

        FieldValidationResult<String> lastName = validationService.validateAlphaRequired(form.getLastName(), "Last Name", 25);
        lastName.toFieldError("lastName").ifPresent(errors::add);

        FieldValidationResult<String> addrLine1 = validationService.validateMandatory(form.getAddrLine1(), "Address Line 1", 50);
        addrLine1.toFieldError("addrLine1").ifPresent(errors::add);

        FieldValidationResult<String> addrLine2 = validationService.validateOptionalText(form.getAddrLine2(), "Address Line 2", 50);
        addrLine2.toFieldError("addrLine2").ifPresent(errors::add);

        FieldValidationResult<String> addrLine3 = validationService.validateAlphaRequired(form.getAddrLine3(), "City", 50);
        addrLine3.toFieldError("addrLine3").ifPresent(errors::add);

        FieldValidationResult<String> addrState = validationService.validateUsState(form.getAddrState());
        addrState.toFieldError("addrState").ifPresent(errors::add);

        FieldValidationResult<String> addrZip = validationService.validateUsZip(form.getAddrZip());
        addrZip.toFieldError("addrZip").ifPresent(errors::add);

        FieldValidationResult<String> addrCountry = validationService.validateAlphaRequired(form.getAddrCountry(), "Country", 3);
        addrCountry.toFieldError("addrCountry").ifPresent(errors::add);

        if (addrState.valid() && addrZip.valid()) {
            FieldValidationResult<String> stateZip = validationService.validateStateZipCombination(addrState.value(), addrZip.value());
            stateZip.toFieldError("addrZip").ifPresent(errors::add);
        }

        FieldValidationResult<String> phone1 = validationService.validateUsPhone(
                form.getPhone1A(), form.getPhone1B(), form.getPhone1C(), "Phone Number 1");
        phone1.toFieldError("phoneNum1").ifPresent(errors::add);

        FieldValidationResult<String> phone2 = validationService.validateUsPhone(
                form.getPhone2A(), form.getPhone2B(), form.getPhone2C(), "Phone Number 2");
        phone2.toFieldError("phoneNum2").ifPresent(errors::add);

        FieldValidationResult<String> govtIssuedId = validationService.validateOptionalText(form.getGovtIssuedId(), "Govt Issued Id", 20);
        govtIssuedId.toFieldError("govtIssuedId").ifPresent(errors::add);

        FieldValidationResult<String> eftAccountId = validationService.validateNumericRequired(form.getEftAccountId(), "EFT Account Id", 10);
        eftAccountId.toFieldError("eftAccountId").ifPresent(errors::add);

        FieldValidationResult<String> priCardHolderInd = validationService.validateYesNo(form.getPriCardHolderInd(), "Primary Card Holder");
        priCardHolderInd.toFieldError("priCardHolderInd").ifPresent(errors::add);

        if (!errors.isEmpty()) {
            return new ValidationOutcome(null, errors);
        }

        AccountSnapshot validated = new AccountSnapshot(
                acctId,
                activeStatus.value(),
                currBal.value(),
                creditLimit.value(),
                cashCreditLimit.value(),
                AccountValidationService.formatIsoDate(openDate.value()),
                AccountValidationService.formatIsoDate(expDate.value()),
                AccountValidationService.formatIsoDate(reissueDate.value()),
                currCycCredit.value(),
                currCycDebit.value(),
                groupId.value(),
                custId,
                firstName.value(),
                middleName.value(),
                lastName.value(),
                addrLine1.value(),
                addrLine2.value(),
                addrLine3.value(),
                addrState.value(),
                addrCountry.value(),
                addrZip.value(),
                phone1.value(),
                phone2.value(),
                ssn.value(),
                govtIssuedId.value(),
                AccountValidationService.formatIsoDate(dob.value()),
                eftAccountId.value(),
                priCardHolderInd.value(),
                fico.value()
        );
        return new ValidationOutcome(validated, errors);
    }

    private LookupOutcome lookupEntities(Long acctId) {
        String formattedAcctId = AccountValidationService.formatAcctId(acctId);

        Optional<CardXrefEntity> xrefOpt = cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(acctId);
        if (xrefOpt.isEmpty()) {
            return LookupOutcome.error("acctId", "XREF_NOT_FOUND",
                    "Account:" + formattedAcctId + " not found in Cross ref file.");
        }
        CardXrefEntity xref = xrefOpt.get();

        Optional<AccountEntity> acctOpt = accountRepository.findById(acctId);
        if (acctOpt.isEmpty()) {
            return LookupOutcome.error("acctId", "ACCT_NOT_FOUND",
                    "Account:" + formattedAcctId + " not found in Acct Master file.");
        }
        AccountEntity acct = acctOpt.get();

        Optional<CustomerEntity> custOpt = customerRepository.findById(xref.getCustId());
        if (custOpt.isEmpty()) {
            return LookupOutcome.error("custId", "CUST_NOT_FOUND",
                    "CustId:" + AccountValidationService.formatCustId(xref.getCustId())
                            + " not found in customer master.");
        }

        return LookupOutcome.ok(xref, acct, custOpt.get());
    }

    private void applySnapshotToEntities(AccountSnapshot validated, AccountEntity acct, CustomerEntity cust) {
        acct.setActiveStatus(validated.activeStatus());
        acct.setCurrBal(validated.currBal());
        acct.setCreditLimit(validated.creditLimit());
        acct.setCashCreditLimit(validated.cashCreditLimit());
        acct.setOpenDate(validated.openDate());
        acct.setExpirationDate(validated.expirationDate());
        acct.setReissueDate(validated.reissueDate());
        acct.setCurrCycCredit(validated.currCycCredit());
        acct.setCurrCycDebit(validated.currCycDebit());
        acct.setAddrZip(validated.addrZip());
        acct.setGroupId(validated.groupId());

        cust.setFirstName(validated.firstName());
        cust.setMiddleName(validated.middleName());
        cust.setLastName(validated.lastName());
        cust.setAddrLine1(validated.addrLine1());
        cust.setAddrLine2(validated.addrLine2());
        cust.setAddrLine3(validated.addrLine3());
        cust.setAddrStateCd(validated.addrState());
        cust.setAddrCountryCd(validated.addrCountry());
        cust.setAddrZip(validated.addrZip());
        cust.setPhoneNum1(validated.phoneNum1());
        cust.setPhoneNum2(validated.phoneNum2());
        cust.setSsn(validated.ssn());
        cust.setGovtIssuedId(validated.govtIssuedId());
        cust.setDobYyyyMmDd(validated.dob());
        cust.setEftAccountId(validated.eftAccountId());
        cust.setPriCardHolderInd(validated.priCardHolderInd());
        cust.setFicoCreditScore(validated.ficoScore());
    }

    private void updateCommareaContext(
            CardDemoCommarea ctx,
            CardXrefEntity xref,
            AccountEntity acct,
            CustomerEntity cust) {
        ctx.setAcctId(AccountValidationService.formatAcctId(acct.getAcctId()));
        ctx.setAcctStatus(acct.getActiveStatus());
        if (xref != null) {
            ctx.setCardNum(xref.getCardNum());
        }
        ctx.setCustId(AccountValidationService.formatCustId(cust.getCustId()));
        ctx.setCustFirstName(cust.getFirstName());
        ctx.setCustMiddleName(cust.getMiddleName());
        ctx.setCustLastName(cust.getLastName());
    }

    private void clearUpdateState(CardDemoCommarea ctx) {
        ctx.putScreenData(KEY_ACTION, null);
        ctx.putScreenData(KEY_OLD_SNAPSHOT, null);
        ctx.putScreenData(KEY_VALIDATED_SNAPSHOT, null);
        ctx.putScreenData(KEY_FORM, null);
    }

    private ScreenResponse.Builder baseBuilder(
            CardDemoCommarea ctx,
            AccountUpdateAction action,
            AccountUpdateForm form) {
        return ScreenResponse.builder(SCREEN_NAME)
                .commarea(ctx)
                .field("tranId", CardDemoConstants.TRAN_ACCT_UPDATE)
                .field("programName", PROGRAM_NAME)
                .field("title01", CardDemoConstants.TITLE_01_TRIMMED)
                .field("title02", CardDemoConstants.TITLE_02_TRIMMED)
                .field("currentDate", clock.formattedDateMmDdYy())
                .field("currentTime", clock.formattedTimeHhMmSs())
                .field("action", action.name())
                .field("form", form)
                .field("canEdit", action == AccountUpdateAction.SHOW_DETAILS
                        || action == AccountUpdateAction.CHANGES_NOT_OK
                        || action == AccountUpdateAction.CHANGES_OKAYED_AND_DONE)
                .field("canSave", action == AccountUpdateAction.CHANGES_OK_NOT_CONFIRMED)
                .field("canCancel", action != AccountUpdateAction.DETAILS_NOT_FETCHED);
    }

    record ValidationOutcome(AccountSnapshot validatedSnapshot, List<ScreenFieldError> errors) {
    }

    private record LookupOutcome(
            boolean found,
            CardXrefEntity xref,
            AccountEntity account,
            CustomerEntity customer,
            String errorField,
            String errorCode,
            String errorMessage) {

        static LookupOutcome ok(CardXrefEntity xref, AccountEntity acct, CustomerEntity cust) {
            return new LookupOutcome(true, xref, acct, cust, null, null, null);
        }

        static LookupOutcome error(String errorField, String errorCode, String errorMessage) {
            return new LookupOutcome(false, null, null, null, errorField, errorCode, errorMessage);
        }
    }
}
