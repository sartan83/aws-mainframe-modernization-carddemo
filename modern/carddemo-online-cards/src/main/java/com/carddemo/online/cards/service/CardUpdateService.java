package com.carddemo.online.cards.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenFieldError;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.repository.CardRepository;
import com.carddemo.online.cards.model.CardDetailDto;
import com.carddemo.online.cards.model.CardScreenConstants;
import com.carddemo.online.cards.model.CardUpdateRequest;
import com.carddemo.online.cards.model.CardUpdateState;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Spring service porting {@code COCRDUPC.cbl} (Credit Card Update, transaction {@code CCUP}).
 * Preserves the exact COBOL state machine ({@code CCUP-CHANGE-ACTION}), field validations
 * (embossed name, active status Y/N, expiry month 1..12, expiry year 1950..2099),
 * change detection, PF5 save with optimistic concurrency check ({@code 9300-CHECK-CHANGE-IN-REC}),
 * PF12 cancel/reload, and PF3 exit.
 */
@Service
public class CardUpdateService {

    private final CardRepository cardRepository;
    private final CardDemoClock clock;

    public CardUpdateService(CardRepository cardRepository, CardDemoClock clock) {
        this.cardRepository = cardRepository;
        this.clock = clock;
    }

    /**
     * Initial screen entry ({@code GET /ui/cocrdup}).
     * If arriving from {@code COCRDLIC} with pre-selected keys in COMMAREA, fetches the card
     * immediately and enters {@link CardUpdateState#SHOW_DETAILS}; otherwise prompts for keys.
     */
    @Transactional(readOnly = true)
    public ScreenResponse openScreen(CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        boolean fromCardList = CardScreenConstants.PGM_CARD_LIST.equals(state.getFromProgram())
                && state.getAcctId() != null && !state.getAcctId().isBlank()
                && state.getCardNum() != null && !state.getCardNum().isBlank();

        state.setToTranId(CardScreenConstants.TRAN_CARD_UPDATE);
        state.setToProgram(CardScreenConstants.PGM_CARD_UPDATE);
        state.setLastMapset(CardScreenConstants.MAPSET_CARD_UPDATE);
        state.setLastMap(CardScreenConstants.MAP_CARD_UPDATE);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        if (fromCardList) {
            return fetchForUpdate(state.getAcctId(), state.getCardNum(), state);
        }

        clearUpdateSessionState(state);
        return buildUpdateResponse(
                CardUpdateState.DETAILS_NOT_FETCHED,
                null,
                "",
                "",
                CardScreenConstants.MSG_PROMPT_FOR_INPUT,
                "",
                MessageSeverity.INFO,
                List.of(),
                state);
    }

    /**
     * Processes one pseudo-conversational step of {@code COCRDUPC} (ENTER, PF5, PF12, PF3).
     */
    @Transactional
    public ScreenResponse process(CardUpdateRequest request, CardDemoCommarea commarea) {
        CardDemoCommarea state = ensureCommarea(commarea);
        CardUpdateRequest req = request == null
                ? new CardUpdateRequest("", "", "", "", "", "", "", CardScreenConstants.AID_ENTER, null)
                : request;
        String action = req.normalizedAction();

        if (CardScreenConstants.AID_PF3.equals(action)) {
            return exitScreen(state);
        }

        CardUpdateState currentState = readUpdateState(state);
        CardDetailDto oldDetails = readOldDetails(state);

        // PF12 = Cancel edits and reload from DB when details have been fetched
        if (CardScreenConstants.AID_PF12.equals(action) && currentState != CardUpdateState.DETAILS_NOT_FETCHED) {
            String acctId = oldDetails != null ? oldDetails.acctId() : req.acctId();
            String cardNum = oldDetails != null ? oldDetails.cardNum() : req.cardNum();
            return fetchForUpdate(acctId, cardNum, state);
        }

        // Fresh key search if details not yet fetched or previous update already completed/failed
        if (currentState == CardUpdateState.DETAILS_NOT_FETCHED
                || currentState == CardUpdateState.CHANGES_OKAYED_AND_DONE
                || currentState.isFailed()
                || oldDetails == null) {
            return fetchForUpdate(req.acctId(), req.cardNum(), state);
        }

        // PF5 = Confirm & commit when changes were validated and await confirmation
        if (CardScreenConstants.AID_PF5.equals(action)
                && currentState == CardUpdateState.CHANGES_OK_NOT_CONFIRMED) {
            CardDetailDto newDetails = readNewDetails(state);
            if (newDetails == null) {
                newDetails = buildProposedDetails(oldDetails, req);
            }
            return commitUpdate(oldDetails, newDetails, state);
        }

        // ENTER while in CHANGES_OK_NOT_CONFIRMED keeps confirmation screen unless user cancels/saves
        if (currentState == CardUpdateState.CHANGES_OK_NOT_CONFIRMED) {
            CardDetailDto newDetails = readNewDetails(state);
            return buildUpdateResponse(
                    CardUpdateState.CHANGES_OK_NOT_CONFIRMED,
                    newDetails != null ? newDetails : oldDetails,
                    oldDetails.acctId(),
                    oldDetails.cardNum(),
                    CardScreenConstants.MSG_UPDATE_PROMPT_CONFIRM,
                    "",
                    MessageSeverity.INFO,
                    List.of(),
                    state);
        }

        // Otherwise we are in SHOW_DETAILS or CHANGES_NOT_OK -> validate edits & detect changes
        return validateEdits(oldDetails, req, state);
    }

    /**
     * Stateless REST update endpoint ({@code PUT /api/cards/{cardNum}}).
     * Runs the exact COBOL validations, change detection, and optimistic concurrency check
     * against {@code request.expectedOriginal()} (if supplied) before committing.
     */
    @Transactional
    public ScreenResponse updateCardDirect(String rawCardNum, CardUpdateRequest request) {
        CardDemoCommarea state = new CardDemoCommarea();
        CardInputValidator.CardNumValidationResult cardValidation =
                CardInputValidator.validateCardNumber(rawCardNum, true);
        if (!cardValidation.isValid()) {
            return buildUpdateResponse(
                    CardUpdateState.DETAILS_NOT_FETCHED,
                    null,
                    request != null && request.acctId() != null ? request.acctId() : "",
                    rawCardNum == null ? "" : rawCardNum.trim(),
                    CardScreenConstants.MSG_PROMPT_FOR_INPUT,
                    cardValidation.errorMessage(),
                    MessageSeverity.ERROR,
                    List.of(new ScreenFieldError("cardNum", cardValidation.errorMessage(), "CARD_INVALID")),
                    state);
        }

        Optional<CardEntity> existingOpt = cardRepository.findById(cardValidation.normalizedCardNum());
        if (existingOpt.isEmpty()) {
            return buildUpdateResponse(
                    CardUpdateState.DETAILS_NOT_FETCHED,
                    null,
                    request != null && request.acctId() != null ? request.acctId() : "",
                    cardValidation.normalizedCardNum(),
                    CardScreenConstants.MSG_PROMPT_FOR_INPUT,
                    CardScreenConstants.MSG_DID_NOT_FIND_ACCTCARD,
                    MessageSeverity.ERROR,
                    List.of(),
                    state);
        }

        CardEntity existing = existingOpt.get();
        if (request != null && request.acctId() != null && !request.acctId().isBlank()) {
            CardInputValidator.AccountValidationResult acctValidation =
                    CardInputValidator.validateAccountId(request.acctId(), false);
            if (acctValidation.isInvalid()) {
                return buildUpdateResponse(
                        CardUpdateState.DETAILS_NOT_FETCHED,
                        null,
                        request.acctId().trim(),
                        cardValidation.normalizedCardNum(),
                        CardScreenConstants.MSG_PROMPT_FOR_INPUT,
                        acctValidation.errorMessage(),
                        MessageSeverity.ERROR,
                        List.of(new ScreenFieldError("acctId", acctValidation.errorMessage(), "ACCT_INVALID")),
                        state);
            }
            if (acctValidation.isValid() && !acctValidation.acctId().equals(existing.getAcctId())) {
                return buildUpdateResponse(
                        CardUpdateState.DETAILS_NOT_FETCHED,
                        null,
                        acctValidation.normalizedAcctId(),
                        cardValidation.normalizedCardNum(),
                        CardScreenConstants.MSG_PROMPT_FOR_INPUT,
                        CardScreenConstants.MSG_DID_NOT_FIND_ACCTCARD,
                        MessageSeverity.ERROR,
                        List.of(),
                        state);
            }
        }

        CardDetailDto currentDbSnapshot = CardDetailDto.fromEntity(existing).normalizedForComparison();
        CardDetailDto baseline = (request != null && request.expectedOriginal() != null)
                ? request.expectedOriginal().normalizedForComparison()
                : currentDbSnapshot;

        ScreenResponse validationResponse = validateEdits(baseline, request, state);
        if (validationResponse.hasErrors()) {
            return validationResponse;
        }

        CardDetailDto newDetails = readNewDetails(state);
        return commitUpdate(baseline, newDetails, state);
    }

    private ScreenResponse fetchForUpdate(String rawAcctId, String rawCardNum, CardDemoCommarea state) {
        CardInputValidator.AccountValidationResult acctValidation =
                CardInputValidator.validateAccountId(rawAcctId, true);
        CardInputValidator.CardNumValidationResult cardValidation =
                CardInputValidator.validateCardNumber(rawCardNum, true);

        List<ScreenFieldError> fieldErrors = new ArrayList<>();
        String errorMessage = null;

        if (acctValidation.isBlank() && cardValidation.isBlank()) {
            errorMessage = CardScreenConstants.MSG_NO_INPUT_RECEIVED;
            fieldErrors.add(new ScreenFieldError("acctId", CardScreenConstants.MSG_ACCT_NOT_PROVIDED, "ACCT_REQUIRED"));
            fieldErrors.add(new ScreenFieldError("cardNum", CardScreenConstants.MSG_CARD_NOT_PROVIDED, "CARD_REQUIRED"));
        } else {
            if (!acctValidation.isValid()) {
                errorMessage = acctValidation.errorMessage();
                fieldErrors.add(new ScreenFieldError("acctId", acctValidation.errorMessage(), "ACCT_INVALID"));
            }
            if (!cardValidation.isValid()) {
                if (errorMessage == null) {
                    errorMessage = cardValidation.errorMessage();
                }
                fieldErrors.add(new ScreenFieldError("cardNum", cardValidation.errorMessage(), "CARD_INVALID"));
            }
        }

        if (errorMessage != null) {
            saveUpdateState(state, CardUpdateState.DETAILS_NOT_FETCHED, null, null);
            return buildUpdateResponse(
                    CardUpdateState.DETAILS_NOT_FETCHED,
                    null,
                    rawAcctId == null ? "" : rawAcctId.trim(),
                    rawCardNum == null ? "" : rawCardNum.trim(),
                    CardScreenConstants.MSG_PROMPT_FOR_INPUT,
                    errorMessage,
                    MessageSeverity.ERROR,
                    fieldErrors,
                    state);
        }

        Optional<CardEntity> found = cardRepository.findById(cardValidation.normalizedCardNum());
        if (found.isEmpty() || !acctValidation.acctId().equals(found.get().getAcctId())) {
            saveUpdateState(state, CardUpdateState.DETAILS_NOT_FETCHED, null, null);
            return buildUpdateResponse(
                    CardUpdateState.DETAILS_NOT_FETCHED,
                    null,
                    acctValidation.normalizedAcctId(),
                    cardValidation.normalizedCardNum(),
                    CardScreenConstants.MSG_PROMPT_FOR_INPUT,
                    CardScreenConstants.MSG_DID_NOT_FIND_ACCTCARD,
                    MessageSeverity.ERROR,
                    List.of(),
                    state);
        }

        CardDetailDto fetched = CardDetailDto.fromEntity(found.get()).normalizedForComparison();
        state.setAcctId(fetched.acctId());
        state.setCardNum(fetched.cardNum());
        saveUpdateState(state, CardUpdateState.SHOW_DETAILS, fetched, null);

        return buildUpdateResponse(
                CardUpdateState.SHOW_DETAILS,
                fetched,
                fetched.acctId(),
                fetched.cardNum(),
                CardScreenConstants.MSG_UPDATE_DETAILS_SHOWN,
                "",
                MessageSeverity.INFO,
                List.of(),
                state);
    }

    private ScreenResponse validateEdits(CardDetailDto oldDetails, CardUpdateRequest req, CardDemoCommarea state) {
        CardDetailDto proposedRaw = buildProposedDetails(oldDetails, req);

        // Change detection (COCRDUPC lines 679-683): compare UPPER-CASE(new) vs UPPER-CASE(old)
        if (isSameCardData(oldDetails.normalizedForComparison(), proposedRaw.normalizedForComparison())) {
            saveUpdateState(state, CardUpdateState.SHOW_DETAILS, oldDetails, null);
            return buildUpdateResponse(
                    CardUpdateState.SHOW_DETAILS,
                    oldDetails,
                    oldDetails.acctId(),
                    oldDetails.cardNum(),
                    CardScreenConstants.MSG_UPDATE_DETAILS_SHOWN,
                    CardScreenConstants.MSG_NO_CHANGES_DETECTED,
                    MessageSeverity.ERROR,
                    List.of(),
                    state);
        }

        List<ScreenFieldError> fieldErrors = new ArrayList<>();
        String firstError = null;

        // 1230-EDIT-NAME
        CardInputValidator.FieldValidationResult nameResult =
                CardInputValidator.validateEmbossedName(req.embossedName());
        if (!nameResult.valid()) {
            firstError = nameResult.errorMessage();
            fieldErrors.add(new ScreenFieldError("embossedName", nameResult.errorMessage(), "NAME_INVALID"));
        }

        // 1240-EDIT-CARDSTATUS
        CardInputValidator.FieldValidationResult statusResult =
                CardInputValidator.validateActiveStatus(req.activeStatus());
        if (!statusResult.valid()) {
            if (firstError == null) {
                firstError = statusResult.errorMessage();
            }
            fieldErrors.add(new ScreenFieldError("activeStatus", statusResult.errorMessage(), "STATUS_INVALID"));
        }

        // 1250-EDIT-EXPIRY-MON
        CardInputValidator.FieldValidationResult monthResult =
                CardInputValidator.validateExpiryMonth(req.expiryMonth());
        if (!monthResult.valid()) {
            if (firstError == null) {
                firstError = monthResult.errorMessage();
            }
            fieldErrors.add(new ScreenFieldError("expiryMonth", monthResult.errorMessage(), "EXPIRY_MONTH_INVALID"));
        }

        // 1260-EDIT-EXPIRY-YEAR
        CardInputValidator.FieldValidationResult yearResult =
                CardInputValidator.validateExpiryYear(req.expiryYear());
        if (!yearResult.valid()) {
            if (firstError == null) {
                firstError = yearResult.errorMessage();
            }
            fieldErrors.add(new ScreenFieldError("expiryYear", yearResult.errorMessage(), "EXPIRY_YEAR_INVALID"));
        }

        if (firstError != null) {
            saveUpdateState(state, CardUpdateState.CHANGES_NOT_OK, oldDetails, proposedRaw);
            return buildUpdateResponse(
                    CardUpdateState.CHANGES_NOT_OK,
                    proposedRaw,
                    oldDetails.acctId(),
                    oldDetails.cardNum(),
                    CardScreenConstants.MSG_UPDATE_PROMPT_CHANGES,
                    firstError,
                    MessageSeverity.ERROR,
                    fieldErrors,
                    state);
        }

        String preservedDay = (oldDetails.expiryDay() == null || oldDetails.expiryDay().isBlank())
                ? "01"
                : oldDetails.expiryDay();
        String newExpDate = yearResult.normalizedValue() + "-" + monthResult.normalizedValue() + "-" + preservedDay;

        CardDetailDto validatedNew = new CardDetailDto(
                oldDetails.acctId(),
                oldDetails.cardNum(),
                oldDetails.cvvCd(),
                nameResult.normalizedValue(),
                monthResult.normalizedValue(),
                yearResult.normalizedValue(),
                preservedDay,
                newExpDate,
                statusResult.normalizedValue());

        saveUpdateState(state, CardUpdateState.CHANGES_OK_NOT_CONFIRMED, oldDetails, validatedNew);
        return buildUpdateResponse(
                CardUpdateState.CHANGES_OK_NOT_CONFIRMED,
                validatedNew,
                oldDetails.acctId(),
                oldDetails.cardNum(),
                CardScreenConstants.MSG_UPDATE_PROMPT_CONFIRM,
                "",
                MessageSeverity.INFO,
                List.of(),
                state);
    }

    private ScreenResponse commitUpdate(CardDetailDto oldDetails, CardDetailDto newDetails, CardDemoCommarea state) {
        Optional<CardEntity> currentOpt = cardRepository.findById(oldDetails.cardNum());
        if (currentOpt.isEmpty()) {
            saveUpdateState(state, CardUpdateState.CHANGES_OKAYED_LOCK_ERROR, oldDetails, newDetails);
            return buildUpdateResponse(
                    CardUpdateState.CHANGES_OKAYED_LOCK_ERROR,
                    newDetails,
                    oldDetails.acctId(),
                    oldDetails.cardNum(),
                    CardScreenConstants.MSG_UPDATE_FAILURE,
                    CardScreenConstants.MSG_COULD_NOT_LOCK,
                    MessageSeverity.ERROR,
                    List.of(),
                    state);
        }

        CardEntity current = currentOpt.get();
        CardDetailDto currentSnapshot = CardDetailDto.fromEntity(current).normalizedForComparison();
        CardDetailDto expectedSnapshot = oldDetails.normalizedForComparison();

        // 9300-CHECK-CHANGE-IN-REC (optimistic concurrency check)
        if (!matchesSnapshot(currentSnapshot, expectedSnapshot)) {
            saveUpdateState(state, CardUpdateState.SHOW_DETAILS, currentSnapshot, null);
            return buildUpdateResponse(
                    CardUpdateState.SHOW_DETAILS,
                    currentSnapshot,
                    currentSnapshot.acctId(),
                    currentSnapshot.cardNum(),
                    CardScreenConstants.MSG_UPDATE_DETAILS_SHOWN,
                    CardScreenConstants.MSG_DATA_CHANGED_BEFORE_UPDATE,
                    MessageSeverity.ERROR,
                    List.of(),
                    state);
        }

        // Apply update and persist
        current.setEmbossedName(newDetails.embossedName());
        current.setExpirationDate(newDetails.expirationDate());
        current.setActiveStatus(newDetails.activeStatus());
        CardEntity saved = cardRepository.save(current);

        CardDetailDto savedDto = CardDetailDto.fromEntity(saved).normalizedForComparison();
        saveUpdateState(state, CardUpdateState.CHANGES_OKAYED_AND_DONE, savedDto, savedDto);
        return buildUpdateResponse(
                CardUpdateState.CHANGES_OKAYED_AND_DONE,
                savedDto,
                savedDto.acctId(),
                savedDto.cardNum(),
                CardScreenConstants.MSG_UPDATE_SUCCESS,
                "",
                MessageSeverity.SUCCESS,
                List.of(),
                state);
    }

    private ScreenResponse exitScreen(CardDemoCommarea state) {
        boolean returnToList = CardScreenConstants.PGM_CARD_LIST.equals(state.getFromProgram());
        String nextTranId = returnToList ? CardScreenConstants.TRAN_CARD_LIST : CardDemoConstants.TRAN_MAIN_MENU;
        String nextProgram = returnToList ? CardScreenConstants.PGM_CARD_LIST : CardDemoConstants.PGM_MAIN_MENU;
        String nextScreen = returnToList ? CardScreenConstants.SCREEN_CARD_LIST : CardScreenConstants.SCREEN_MAIN_MENU;

        if (returnToList) {
            state.setAcctId("");
            state.setCardNum("");
        }
        clearUpdateSessionState(state);
        state.setFromTranId(CardScreenConstants.TRAN_CARD_UPDATE);
        state.setFromProgram(CardScreenConstants.PGM_CARD_UPDATE);
        state.setToTranId(nextTranId);
        state.setToProgram(nextProgram);
        state.setLastMapset(CardScreenConstants.MAPSET_CARD_UPDATE);
        state.setLastMap(CardScreenConstants.MAP_CARD_UPDATE);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);

        return ScreenResponse.builder(nextScreen)
                .commarea(state)
                .message(CardScreenConstants.MSG_EXIT)
                .messageSeverity(MessageSeverity.INFO)
                .field("tranId", CardScreenConstants.TRAN_CARD_UPDATE)
                .field("programName", CardScreenConstants.PGM_CARD_UPDATE)
                .field("title01", CardDemoConstants.TITLE_01_TRIMMED)
                .field("title02", CardDemoConstants.TITLE_02_TRIMMED)
                .field("currentDate", clock.formattedDateMmDdYy())
                .field("currentTime", clock.formattedTimeHhMmSs())
                .build();
    }

    private static CardDetailDto buildProposedDetails(CardDetailDto oldDetails, CardUpdateRequest req) {
        String expDay = (oldDetails.expiryDay() == null || oldDetails.expiryDay().isBlank())
                ? (req.expiryDay() == null ? "01" : req.expiryDay().trim())
                : oldDetails.expiryDay();
        String expMon = req.expiryMonth() == null ? "" : req.expiryMonth().trim();
        String expYear = req.expiryYear() == null ? "" : req.expiryYear().trim();
        String expDate = expYear + "-" + expMon + "-" + expDay;
        return new CardDetailDto(
                oldDetails.acctId(),
                oldDetails.cardNum(),
                oldDetails.cvvCd(),
                req.embossedName() == null ? "" : req.embossedName().trim(),
                expMon,
                expYear,
                expDay,
                expDate,
                req.activeStatus() == null ? "" : req.activeStatus().trim());
    }

    private static boolean isSameCardData(CardDetailDto oldNorm, CardDetailDto newNorm) {
        return Objects.equals(oldNorm.embossedName(), newNorm.embossedName())
                && Objects.equals(oldNorm.expiryYear(), newNorm.expiryYear())
                && Objects.equals(oldNorm.expiryMonth(), newNorm.expiryMonth())
                && Objects.equals(oldNorm.expiryDay(), newNorm.expiryDay())
                && Objects.equals(oldNorm.activeStatus(), newNorm.activeStatus());
    }

    /**
     * Exact port of {@code 9300-CHECK-CHANGE-IN-REC} comparing CVV, embossed name (uppercased),
     * expiry year/month/day, and active status.
     */
    private static boolean matchesSnapshot(CardDetailDto currentNorm, CardDetailDto expectedNorm) {
        boolean cvvMatches = expectedNorm.cvvCd() == null
                || Objects.equals(currentNorm.cvvCd(), expectedNorm.cvvCd());
        return cvvMatches
                && Objects.equals(currentNorm.embossedName(), expectedNorm.embossedName())
                && Objects.equals(currentNorm.expiryYear(), expectedNorm.expiryYear())
                && Objects.equals(currentNorm.expiryMonth(), expectedNorm.expiryMonth())
                && Objects.equals(currentNorm.expiryDay(), expectedNorm.expiryDay())
                && Objects.equals(currentNorm.activeStatus(), expectedNorm.activeStatus());
    }

    private ScreenResponse buildUpdateResponse(
            CardUpdateState updateState,
            CardDetailDto card,
            String acctId,
            String cardNum,
            String infoMessage,
            String errorMessage,
            MessageSeverity severity,
            List<ScreenFieldError> fieldErrors,
            CardDemoCommarea commarea) {
        String effectiveMessage = (errorMessage != null && !errorMessage.isEmpty()) ? errorMessage : infoMessage;
        boolean keysEditable = updateState == CardUpdateState.DETAILS_NOT_FETCHED;
        boolean detailsEditable = updateState == CardUpdateState.SHOW_DETAILS
                || updateState == CardUpdateState.CHANGES_NOT_OK;
        boolean confirmPending = updateState == CardUpdateState.CHANGES_OK_NOT_CONFIRMED;

        ScreenResponse.Builder builder = ScreenResponse.builder(CardScreenConstants.SCREEN_CARD_UPDATE)
                .commarea(commarea)
                .message(effectiveMessage)
                .messageSeverity(severity)
                .fieldErrors(fieldErrors)
                .field("tranId", CardScreenConstants.TRAN_CARD_UPDATE)
                .field("programName", CardScreenConstants.PGM_CARD_UPDATE)
                .field("title01", CardDemoConstants.TITLE_01_TRIMMED)
                .field("title02", CardDemoConstants.TITLE_02_TRIMMED)
                .field("currentDate", clock.formattedDateMmDdYy())
                .field("currentTime", clock.formattedTimeHhMmSs())
                .field("acctId", acctId == null ? "" : acctId)
                .field("cardNum", cardNum == null ? "" : cardNum)
                .field("updateState", updateState.name())
                .field("infoMessage", infoMessage == null ? "" : infoMessage)
                .field("errorMessage", errorMessage == null ? "" : errorMessage)
                .field("keysEditable", keysEditable)
                .field("detailsEditable", detailsEditable)
                .field("confirmPending", confirmPending);

        if (card != null) {
            builder.field("card", card);
        }
        return builder.build();
    }

    private static void saveUpdateState(
            CardDemoCommarea state, CardUpdateState updateState, CardDetailDto oldDetails, CardDetailDto newDetails) {
        state.putScreenData(CardScreenConstants.KEY_UPDATE_STATE, updateState.name());
        state.putScreenData(CardScreenConstants.KEY_UPDATE_OLD_DETAILS, oldDetails);
        state.putScreenData(CardScreenConstants.KEY_UPDATE_NEW_DETAILS, newDetails);
    }

    private static void clearUpdateSessionState(CardDemoCommarea state) {
        state.putScreenData(CardScreenConstants.KEY_UPDATE_STATE, CardUpdateState.DETAILS_NOT_FETCHED.name());
        state.putScreenData(CardScreenConstants.KEY_UPDATE_OLD_DETAILS, null);
        state.putScreenData(CardScreenConstants.KEY_UPDATE_NEW_DETAILS, null);
    }

    private static CardUpdateState readUpdateState(CardDemoCommarea state) {
        Object raw = state.getScreenDataValue(CardScreenConstants.KEY_UPDATE_STATE);
        if (raw instanceof CardUpdateState s) {
            return s;
        }
        if (raw instanceof String str && !str.isBlank()) {
            try {
                return CardUpdateState.valueOf(str);
            } catch (IllegalArgumentException ignored) {
                return CardUpdateState.DETAILS_NOT_FETCHED;
            }
        }
        return CardUpdateState.DETAILS_NOT_FETCHED;
    }

    private static CardDetailDto readOldDetails(CardDemoCommarea state) {
        Object raw = state.getScreenDataValue(CardScreenConstants.KEY_UPDATE_OLD_DETAILS);
        return raw instanceof CardDetailDto dto ? dto : null;
    }

    private static CardDetailDto readNewDetails(CardDemoCommarea state) {
        Object raw = state.getScreenDataValue(CardScreenConstants.KEY_UPDATE_NEW_DETAILS);
        return raw instanceof CardDetailDto dto ? dto : null;
    }

    private static CardDemoCommarea ensureCommarea(CardDemoCommarea commarea) {
        return commarea != null ? commarea : new CardDemoCommarea();
    }
}
