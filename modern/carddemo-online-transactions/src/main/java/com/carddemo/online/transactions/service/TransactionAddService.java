package com.carddemo.online.transactions.service;

import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.DateValidationService;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.online.transactions.dto.TransactionAddRequest;
import com.carddemo.online.transactions.dto.TransactionDetailDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Spring service port of {@code COTRN02C.cbl} (Add Transaction, CICS Tran {@code CT02}).
 * Preserves exact COBOL key cross-validation ({@code CCXREF} / {@code CXACAIX}),
 * field/amount/date validations ({@code CSUTLDTC}), confirmation prompt,
 * PF5 copy-last-transaction, and next 16-digit sequence {@code TRAN-ID} generation.
 */
@Service
public class TransactionAddService {

    public static final String SCREEN_ADD = "COTRN02C";
    public static final String SCREEN_MAIN_MENU = CardDemoConstants.PGM_MAIN_MENU;

    // Exact COBOL messages from COTRN02C.cbl
    public static final String MSG_ACCT_OR_CARD_REQUIRED = "Account or Card Number must be entered...";
    public static final String MSG_ACCT_NUMERIC = "Account ID must be Numeric...";
    public static final String MSG_ACCT_NOT_FOUND = "Account ID NOT found...";
    public static final String MSG_CARD_NUMERIC = "Card Number must be Numeric...";
    public static final String MSG_CARD_NOT_FOUND = "Card Number NOT found...";
    public static final String MSG_ACCT_CARD_MISMATCH = "Account ID and Card Number do not match...";

    public static final String MSG_TYPE_EMPTY = "Type CD can NOT be empty...";
    public static final String MSG_CAT_EMPTY = "Category CD can NOT be empty...";
    public static final String MSG_SOURCE_EMPTY = "Source can NOT be empty...";
    public static final String MSG_DESC_EMPTY = "Description can NOT be empty...";
    public static final String MSG_AMT_EMPTY = "Amount can NOT be empty...";
    public static final String MSG_ORIG_DATE_EMPTY = "Orig Date can NOT be empty...";
    public static final String MSG_PROC_DATE_EMPTY = "Proc Date can NOT be empty...";
    public static final String MSG_MERCHANT_ID_EMPTY = "Merchant ID can NOT be empty...";
    public static final String MSG_MERCHANT_NAME_EMPTY = "Merchant Name can NOT be empty...";
    public static final String MSG_MERCHANT_CITY_EMPTY = "Merchant City can NOT be empty...";
    public static final String MSG_MERCHANT_ZIP_EMPTY = "Merchant Zip can NOT be empty...";

    public static final String MSG_TYPE_NUMERIC = "Type CD must be Numeric...";
    public static final String MSG_CAT_NUMERIC = "Category CD must be Numeric...";
    public static final String MSG_AMT_FORMAT = "Amount should be in format -99999999.99";
    public static final String MSG_ORIG_DATE_FORMAT = "Orig Date should be in format YYYY-MM-DD";
    public static final String MSG_PROC_DATE_FORMAT = "Proc Date should be in format YYYY-MM-DD";
    public static final String MSG_ORIG_DATE_INVALID = "Orig Date - Not a valid date...";
    public static final String MSG_PROC_DATE_INVALID = "Proc Date - Not a valid date...";
    public static final String MSG_MERCHANT_ID_NUMERIC = "Merchant ID must be Numeric...";

    public static final String MSG_CONFIRM_PROMPT = "Confirm to add this transaction...";
    public static final String MSG_INVALID_CONFIRM = "Invalid value. Valid values are (Y/N)...";
    public static final String MSG_TRAN_ID_DUPLICATE = "Tran ID already exist...";
    public static final String MSG_TRAN_NOT_FOUND = "Transaction ID NOT found...";

    private static final Pattern AMOUNT_PATTERN = Pattern.compile("^[+-]\\d{8}\\.\\d{2}$");
    private static final Pattern DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private final TransactionRepository transactionRepository;
    private final CardXrefRepository cardXrefRepository;
    private final DateValidationService dateValidationService;

    public TransactionAddService(
            TransactionRepository transactionRepository,
            CardXrefRepository cardXrefRepository,
            DateValidationService dateValidationService) {
        this.transactionRepository = transactionRepository;
        this.cardXrefRepository = cardXrefRepository;
        this.dateValidationService = dateValidationService;
    }

    /**
     * Validates and adds a transaction ({@code PROCESS-ENTER-KEY} + {@code ADD-TRANSACTION}).
     */
    @Transactional
    public ScreenResponse addTransaction(TransactionAddRequest request, CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea != null ? commarea : new CardDemoCommarea();
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        TransactionAddRequest form = request != null ? copyRequest(request) : new TransactionAddRequest();

        // 1. Validate Account ID / Card Number cross-reference (VALIDATE-INPUT-KEY-FIELDS)
        ScreenResponse keyError = validateAndResolveKeyFields(form, state);
        if (keyError != null) {
            return keyError;
        }

        // 2. Validate required data fields and formats (VALIDATE-INPUT-DATA-FIELDS)
        ScreenResponse dataError = validateDataFields(form, state);
        if (dataError != null) {
            return dataError;
        }

        // 3. Confirmation check (EVALUATE CONFIRMI)
        String confirm = TransactionFormatting.trimToEmpty(form.getConfirm());
        if (confirm.isEmpty() || "N".equalsIgnoreCase(confirm)) {
            return ScreenResponse.builder(SCREEN_ADD)
                    .message(MSG_CONFIRM_PROMPT)
                    .messageSeverity(MessageSeverity.INFO)
                    .fieldError("confirm", MSG_CONFIRM_PROMPT, "CONFIRM_REQUIRED")
                    .field("form", form)
                    .commarea(state)
                    .build();
        }
        if (!"Y".equalsIgnoreCase(confirm)) {
            return errorResponse("confirm", MSG_INVALID_CONFIRM, "INVALID_CONFIRM", form, state);
        }

        // 4. Generate next 16-digit sequence TRAN-ID and persist (ADD-TRANSACTION)
        String nextTranId = generateNextTranId();
        if (transactionRepository.existsById(nextTranId)) {
            return errorResponse("tranId", MSG_TRAN_ID_DUPLICATE, "DUPLICATE_TRAN_ID", form, state);
        }

        TransactionEntity entity = new TransactionEntity();
        entity.setTranId(nextTranId);
        entity.setTranCardNum(form.getCardNum().trim());
        entity.setTranTypeCd(form.getTranTypeCd().trim());
        entity.setTranCatCd(Integer.parseInt(form.getTranCatCd().trim()));
        entity.setTranSource(form.getTranSource().trim());
        entity.setTranDesc(form.getTranDesc().trim());
        entity.setTranAmt(new BigDecimal(form.getTranAmt().trim()));
        entity.setTranMerchantId(Long.parseLong(form.getMerchantId().trim()));
        entity.setTranMerchantName(form.getMerchantName().trim());
        entity.setTranMerchantCity(form.getMerchantCity().trim());
        entity.setTranMerchantZip(form.getMerchantZip().trim());
        entity.setTranOrigTs(form.getTranOrigDate().trim());
        entity.setTranProcTs(form.getTranProcDate().trim());

        TransactionEntity saved = transactionRepository.save(entity);
        TransactionDetailDto detail = TransactionViewService.toDetailDto(saved);
        String successMsg = "Transaction added successfully.  Your Tran ID is " + saved.getTranId() + ".";

        return ScreenResponse.builder(SCREEN_ADD)
                .message(successMsg)
                .messageSeverity(MessageSeverity.SUCCESS)
                .field("tranId", saved.getTranId())
                .field("transaction", detail)
                .field("form", new TransactionAddRequest())
                .commarea(state)
                .build();
    }

    /**
     * PF5 — Copy last transaction data ({@code COPY-LAST-TRAN-DATA}).
     */
    @Transactional(readOnly = true)
    public ScreenResponse copyLastTransaction(String acctId, String cardNum, CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea != null ? commarea : new CardDemoCommarea();
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_REENTER);

        TransactionAddRequest form = new TransactionAddRequest();
        form.setAcctId(acctId);
        form.setCardNum(cardNum);

        ScreenResponse keyError = validateAndResolveKeyFields(form, state);
        if (keyError != null) {
            return keyError;
        }

        Optional<TransactionEntity> lastOpt = transactionRepository.findTopByOrderByTranIdDesc();
        if (lastOpt.isEmpty()) {
            return errorResponse("tranId", MSG_TRAN_NOT_FOUND, "NOT_FOUND", form, state);
        }

        TransactionEntity last = lastOpt.get();
        form.setTranTypeCd(last.getTranTypeCd());
        form.setTranCatCd(last.getTranCatCd() != null ? String.valueOf(last.getTranCatCd()) : "");
        form.setTranSource(last.getTranSource());
        form.setTranAmt(TransactionFormatting.formatCobolAmount(last.getTranAmt()));
        form.setTranDesc(last.getTranDesc());
        form.setTranOrigDate(TransactionFormatting.extractYyyyMmDd(last.getTranOrigTs()));
        form.setTranProcDate(TransactionFormatting.extractYyyyMmDd(last.getTranProcTs()));
        form.setMerchantId(last.getTranMerchantId() != null ? String.valueOf(last.getTranMerchantId()) : "");
        form.setMerchantName(last.getTranMerchantName());
        form.setMerchantCity(last.getTranMerchantCity());
        form.setMerchantZip(last.getTranMerchantZip());
        form.setConfirm("");

        return ScreenResponse.builder(SCREEN_ADD)
                .message(MSG_CONFIRM_PROMPT)
                .messageSeverity(MessageSeverity.INFO)
                .field("form", form)
                .commarea(state)
                .build();
    }

    /**
     * PF4 — Clear screen ({@code CLEAR-CURRENT-SCREEN}).
     */
    public ScreenResponse clearScreen(CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea != null ? commarea : new CardDemoCommarea();
        return ScreenResponse.builder(SCREEN_ADD)
                .message("")
                .messageSeverity(MessageSeverity.INFO)
                .field("form", new TransactionAddRequest())
                .commarea(state)
                .build();
    }

    /**
     * PF3 — Return to calling program or {@code COMEN01C}.
     */
    public ScreenResponse returnToPrevious(CardDemoCommarea commarea) {
        CardDemoCommarea state = commarea != null ? commarea : new CardDemoCommarea();
        String target = TransactionFormatting.isBlank(state.getFromProgram())
                ? SCREEN_MAIN_MENU
                : state.getFromProgram().trim();
        state.setFromTranId(CardDemoConstants.TRAN_TRAN_ADD);
        state.setFromProgram(SCREEN_ADD);
        state.setToProgram(target);
        state.setPgmContext(CardDemoCommarea.PGM_CONTEXT_ENTER);
        return ScreenResponse.ok(target, state);
    }

    /**
     * Generates the next 16-digit zero-padded sequential transaction ID
     * ({@code HIGH-VALUES STARTBR + READPREV + ADD 1 TO WS-TRAN-ID-N}).
     */
    public String generateNextTranId() {
        Optional<TransactionEntity> lastOpt = transactionRepository.findTopByOrderByTranIdDesc();
        if (lastOpt.isEmpty()) {
            return String.format("%016d", 1L);
        }
        String lastId = TransactionFormatting.trimToEmpty(lastOpt.get().getTranId());
        BigInteger nextVal = TransactionFormatting.isAllDigits(lastId)
                ? new BigInteger(lastId).add(BigInteger.ONE)
                : BigInteger.ONE;
        String digits = nextVal.toString();
        if (digits.length() >= 16) {
            return digits.substring(digits.length() - 16);
        }
        return "0".repeat(16 - digits.length()) + digits;
    }

    private ScreenResponse validateAndResolveKeyFields(TransactionAddRequest form, CardDemoCommarea state) {
        String acctIdStr = TransactionFormatting.trimToEmpty(form.getAcctId());
        String cardNumStr = TransactionFormatting.trimToEmpty(form.getCardNum());

        if (acctIdStr.isEmpty() && cardNumStr.isEmpty()) {
            return errorResponse("acctId", MSG_ACCT_OR_CARD_REQUIRED, "REQUIRED", form, state);
        }

        if (!acctIdStr.isEmpty()) {
            if (!TransactionFormatting.isAllDigits(acctIdStr)) {
                return errorResponse("acctId", MSG_ACCT_NUMERIC, "NUMERIC_REQUIRED", form, state);
            }
            long acctIdVal = Long.parseLong(acctIdStr);
            List<CardXrefEntity> xrefs = cardXrefRepository.findByAcctId(acctIdVal);
            if (xrefs.isEmpty()) {
                return errorResponse("acctId", MSG_ACCT_NOT_FOUND, "NOT_FOUND", form, state);
            }
            form.setAcctId(String.format("%011d", acctIdVal));

            if (!cardNumStr.isEmpty()) {
                if (!TransactionFormatting.isAllDigits(cardNumStr)) {
                    return errorResponse("cardNum", MSG_CARD_NUMERIC, "NUMERIC_REQUIRED", form, state);
                }
                Optional<CardXrefEntity> cardXref = cardXrefRepository.findById(cardNumStr);
                if (cardXref.isEmpty()) {
                    return errorResponse("cardNum", MSG_CARD_NOT_FOUND, "NOT_FOUND", form, state);
                }
                if (!Long.valueOf(acctIdVal).equals(cardXref.get().getAcctId())) {
                    return errorResponse("cardNum", MSG_ACCT_CARD_MISMATCH, "MISMATCH", form, state);
                }
                form.setCardNum(cardXref.get().getCardNum());
            } else {
                // Mirror CXACAIX read: resolve card number from account
                CardXrefEntity first = cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(acctIdVal)
                        .orElse(xrefs.getFirst());
                form.setCardNum(first.getCardNum());
            }
            return null;
        }

        // Only cardNum provided -> mirror CCXREF read
        if (!TransactionFormatting.isAllDigits(cardNumStr)) {
            return errorResponse("cardNum", MSG_CARD_NUMERIC, "NUMERIC_REQUIRED", form, state);
        }
        Optional<CardXrefEntity> cardXref = cardXrefRepository.findById(cardNumStr);
        if (cardXref.isEmpty()) {
            return errorResponse("cardNum", MSG_CARD_NOT_FOUND, "NOT_FOUND", form, state);
        }
        form.setCardNum(cardXref.get().getCardNum());
        form.setAcctId(String.format("%011d", cardXref.get().getAcctId()));
        return null;
    }

    private ScreenResponse validateDataFields(TransactionAddRequest form, CardDemoCommarea state) {
        // Required field checks in exact COTRN02C EVALUATE order
        if (TransactionFormatting.isBlank(form.getTranTypeCd())) {
            return errorResponse("tranTypeCd", MSG_TYPE_EMPTY, "REQUIRED", form, state);
        }
        if (TransactionFormatting.isBlank(form.getTranCatCd())) {
            return errorResponse("tranCatCd", MSG_CAT_EMPTY, "REQUIRED", form, state);
        }
        if (TransactionFormatting.isBlank(form.getTranSource())) {
            return errorResponse("tranSource", MSG_SOURCE_EMPTY, "REQUIRED", form, state);
        }
        if (TransactionFormatting.isBlank(form.getTranDesc())) {
            return errorResponse("tranDesc", MSG_DESC_EMPTY, "REQUIRED", form, state);
        }
        if (TransactionFormatting.isBlank(form.getTranAmt())) {
            return errorResponse("tranAmt", MSG_AMT_EMPTY, "REQUIRED", form, state);
        }
        if (TransactionFormatting.isBlank(form.getTranOrigDate())) {
            return errorResponse("tranOrigDate", MSG_ORIG_DATE_EMPTY, "REQUIRED", form, state);
        }
        if (TransactionFormatting.isBlank(form.getTranProcDate())) {
            return errorResponse("tranProcDate", MSG_PROC_DATE_EMPTY, "REQUIRED", form, state);
        }
        if (TransactionFormatting.isBlank(form.getMerchantId())) {
            return errorResponse("merchantId", MSG_MERCHANT_ID_EMPTY, "REQUIRED", form, state);
        }
        if (TransactionFormatting.isBlank(form.getMerchantName())) {
            return errorResponse("merchantName", MSG_MERCHANT_NAME_EMPTY, "REQUIRED", form, state);
        }
        if (TransactionFormatting.isBlank(form.getMerchantCity())) {
            return errorResponse("merchantCity", MSG_MERCHANT_CITY_EMPTY, "REQUIRED", form, state);
        }
        if (TransactionFormatting.isBlank(form.getMerchantZip())) {
            return errorResponse("merchantZip", MSG_MERCHANT_ZIP_EMPTY, "REQUIRED", form, state);
        }

        // Numeric code checks
        String typeCd = form.getTranTypeCd().trim();
        if (!TransactionFormatting.isAllDigits(typeCd)) {
            return errorResponse("tranTypeCd", MSG_TYPE_NUMERIC, "NUMERIC_REQUIRED", form, state);
        }
        String catCd = form.getTranCatCd().trim();
        if (!TransactionFormatting.isAllDigits(catCd)) {
            return errorResponse("tranCatCd", MSG_CAT_NUMERIC, "NUMERIC_REQUIRED", form, state);
        }

        // Amount format check: ±99999999.99
        String amtStr = form.getTranAmt().trim();
        if (!AMOUNT_PATTERN.matcher(amtStr).matches()) {
            return errorResponse("tranAmt", MSG_AMT_FORMAT, "INVALID_FORMAT", form, state);
        }

        // Orig/Proc date format checks: YYYY-MM-DD
        String origDate = form.getTranOrigDate().trim();
        if (!DATE_PATTERN.matcher(origDate).matches()) {
            return errorResponse("tranOrigDate", MSG_ORIG_DATE_FORMAT, "INVALID_FORMAT", form, state);
        }
        String procDate = form.getTranProcDate().trim();
        if (!DATE_PATTERN.matcher(procDate).matches()) {
            return errorResponse("tranProcDate", MSG_PROC_DATE_FORMAT, "INVALID_FORMAT", form, state);
        }

        // Normalize formatted amount
        form.setTranAmt(TransactionFormatting.formatCobolAmount(new BigDecimal(amtStr)));

        // CSUTLDTC calendar date validation
        DateValidationService.DateValidationResult origResult = dateValidationService.validateYyyyMmDd(origDate);
        if (!origResult.valid() && !origResult.isUnsupportedRange()) {
            return errorResponse("tranOrigDate", MSG_ORIG_DATE_INVALID, "INVALID_DATE", form, state);
        }
        DateValidationService.DateValidationResult procResult = dateValidationService.validateYyyyMmDd(procDate);
        if (!procResult.valid() && !procResult.isUnsupportedRange()) {
            return errorResponse("tranProcDate", MSG_PROC_DATE_INVALID, "INVALID_DATE", form, state);
        }

        // Merchant ID numeric check
        String merchantId = form.getMerchantId().trim();
        if (!TransactionFormatting.isAllDigits(merchantId)) {
            return errorResponse("merchantId", MSG_MERCHANT_ID_NUMERIC, "NUMERIC_REQUIRED", form, state);
        }

        return null;
    }

    private static ScreenResponse errorResponse(
            String field, String message, String code, TransactionAddRequest form, CardDemoCommarea state) {
        return ScreenResponse.builder(SCREEN_ADD)
                .message(message)
                .messageSeverity(MessageSeverity.ERROR)
                .fieldError(field, message, code)
                .field("form", form)
                .commarea(state)
                .build();
    }

    private static TransactionAddRequest copyRequest(TransactionAddRequest src) {
        TransactionAddRequest copy = new TransactionAddRequest();
        copy.setAcctId(src.getAcctId());
        copy.setCardNum(src.getCardNum());
        copy.setTranTypeCd(src.getTranTypeCd());
        copy.setTranCatCd(src.getTranCatCd());
        copy.setTranSource(src.getTranSource());
        copy.setTranDesc(src.getTranDesc());
        copy.setTranAmt(src.getTranAmt());
        copy.setTranOrigDate(src.getTranOrigDate());
        copy.setTranProcDate(src.getTranProcDate());
        copy.setMerchantId(src.getMerchantId());
        copy.setMerchantName(src.getMerchantName());
        copy.setMerchantCity(src.getMerchantCity());
        copy.setMerchantZip(src.getMerchantZip());
        copy.setConfirm(src.getConfirm());
        return copy;
    }
}
