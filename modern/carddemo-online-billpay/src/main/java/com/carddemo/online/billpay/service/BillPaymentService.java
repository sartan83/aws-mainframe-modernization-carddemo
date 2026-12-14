package com.carddemo.online.billpay.service;

import com.carddemo.common.CardDemoClock;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenFieldError;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.online.billpay.BillPaymentConstants;
import com.carddemo.online.billpay.dto.BillPaymentResult;
import com.carddemo.online.billpay.dto.BillPaymentResult.Outcome;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Spring service implementing the exact COBOL business logic of {@code COBIL00C.cbl}
 * (Bill Payment — CICS transaction {@code CB00}).
 */
@Service
public class BillPaymentService {

    private static final Pattern ELEVEN_DIGITS = Pattern.compile("^\\d{11}$");
    private static final BigDecimal ZERO_BALANCE = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final AccountRepository accountRepository;
    private final CardXrefRepository cardXrefRepository;
    private final TransactionRepository transactionRepository;
    private final CardDemoClock clock;

    public BillPaymentService(
            AccountRepository accountRepository,
            CardXrefRepository cardXrefRepository,
            TransactionRepository transactionRepository,
            CardDemoClock clock) {
        this.accountRepository = accountRepository;
        this.cardXrefRepository = cardXrefRepository;
        this.transactionRepository = transactionRepository;
        this.clock = clock;
    }

    /**
     * Looks up an account balance for Bill Payment without confirming payment
     * (equivalent to pressing ENTER with blank {@code CONFIRM}).
     */
    @Transactional(readOnly = true)
    public BillPaymentResult lookupAccount(String acctIdInput) {
        return processBillPaymentInternal(acctIdInput, "");
    }

    /**
     * Processes the Bill Payment screen ENTER action ({@code PROCESS-ENTER-KEY} in {@code COBIL00C.cbl}).
     * When confirmed ({@code Y}/{@code y}) on an account with positive balance, atomically inserts
     * the bill-payment {@code TRANSACT} record and zeroes {@code ACCTDAT.CURR_BAL}.
     */
    @Transactional
    public BillPaymentResult processBillPayment(String acctIdInput, String confirmInput) {
        return processBillPaymentInternal(acctIdInput, confirmInput);
    }

    /**
     * Clears the Bill Payment screen fields ({@code CLEAR-CURRENT-SCREEN} / PF4).
     */
    public BillPaymentResult clearScreen() {
        return new BillPaymentResult(
                Outcome.CLEARED,
                "",
                null,
                "",
                "",
                null,
                null,
                "",
                MessageSeverity.INFO,
                true,
                false,
                false,
                BillPaymentConstants.FIELD_ACCT_ID,
                List.of());
    }

    /**
     * Formats a balance according to COBOL {@code WS-CURR-BAL PIC +9999999999.99}.
     */
    public static String formatBalance(BigDecimal balance) {
        if (balance == null) {
            return "";
        }
        DecimalFormat df = new DecimalFormat("+0000000000.00;-0000000000.00", DecimalFormatSymbols.getInstance(Locale.US));
        return df.format(balance.setScale(2, RoundingMode.HALF_UP));
    }

    /**
     * Converts a {@link BillPaymentResult} into the standard {@link ScreenResponse} contract.
     */
    public ScreenResponse toScreenResponse(BillPaymentResult result, CardDemoCommarea commarea) {
        ScreenResponse.Builder builder = ScreenResponse.builder(BillPaymentConstants.PGM_NAME)
                .message(result.message())
                .messageSeverity(result.severity())
                .commarea(commarea)
                .fieldErrors(result.fieldErrors())
                .field("trnName", BillPaymentConstants.TRAN_ID)
                .field("pgmName", BillPaymentConstants.PGM_NAME)
                .field("title01", CardDemoConstants.TITLE_01_TRIMMED)
                .field("title02", CardDemoConstants.TITLE_02_TRIMMED)
                .field("curDate", clock.formattedDateMmDdYy())
                .field("curTime", clock.formattedTimeHhMmSs())
                .field("acctId", result.acctId())
                .field("formattedBalance", result.formattedBalance())
                .field("confirm", result.confirm())
                .field("cleared", result.cleared())
                .field("paymentCompleted", result.paymentCompleted())
                .field("requiresConfirmation", result.requiresConfirmation())
                .field("focusField", result.focusField());

        if (result.currentBalance() != null) {
            builder.field("currentBalance", result.currentBalance());
        }
        if (result.transactionId() != null) {
            builder.field("transactionId", result.transactionId());
        }
        if (result.paidAmount() != null) {
            builder.field("paidAmount", result.paidAmount());
        }
        return builder.build();
    }

    private BillPaymentResult processBillPaymentInternal(String acctIdInput, String confirmInput) {
        String rawAcctId = acctIdInput == null ? "" : acctIdInput.trim();
        String rawConfirm = confirmInput == null ? "" : confirmInput.trim();

        // 1. Validate Account ID is non-empty (COBIL00C.cbl lines 158-167)
        if (rawAcctId.isEmpty()) {
            return validationError(
                    "",
                    null,
                    rawConfirm,
                    BillPaymentConstants.MSG_ACCT_ID_EMPTY,
                    BillPaymentConstants.FIELD_ACCT_ID,
                    "ACCT_ID_EMPTY");
        }

        // 2. Validate 11-digit numeric Account ID (COBIL00.bms ACTIDIN LENGTH=11 / CVACT01Y PIC 9(11))
        if (!ELEVEN_DIGITS.matcher(rawAcctId).matches()) {
            return validationError(
                    rawAcctId,
                    null,
                    rawConfirm,
                    BillPaymentConstants.MSG_ACCT_ID_INVALID,
                    BillPaymentConstants.FIELD_ACCT_ID,
                    "ACCT_ID_INVALID");
        }

        // 3. Evaluate CONFIRM flag (COBIL00C.cbl lines 173-191)
        boolean confirmPay;
        if ("Y".equalsIgnoreCase(rawConfirm)) {
            confirmPay = true;
        } else if ("N".equalsIgnoreCase(rawConfirm)) {
            return clearScreen();
        } else if (rawConfirm.isEmpty()) {
            confirmPay = false;
        } else {
            return validationError(
                    rawAcctId,
                    null,
                    rawConfirm,
                    BillPaymentConstants.MSG_INVALID_CONFIRM,
                    BillPaymentConstants.FIELD_CONFIRM,
                    "CONFIRM_INVALID");
        }

        // 4. Read ACCTDAT (COBIL00C.cbl READ-ACCTDAT-FILE)
        long acctIdNum = Long.parseLong(rawAcctId);
        Optional<AccountEntity> accountOpt = accountRepository.findById(acctIdNum);
        if (accountOpt.isEmpty()) {
            return notFoundError(rawAcctId, rawConfirm);
        }

        AccountEntity account = accountOpt.get();
        BigDecimal currBal = account.getCurrBal() == null
                ? ZERO_BALANCE
                : account.getCurrBal().setScale(2, RoundingMode.HALF_UP);
        String formattedBal = formatBalance(currBal);

        // 5. Check positive balance (COBIL00C.cbl lines 197-206)
        if (currBal.compareTo(BigDecimal.ZERO) <= 0) {
            return new BillPaymentResult(
                    Outcome.NOTHING_TO_PAY,
                    rawAcctId,
                    currBal,
                    formattedBal,
                    rawConfirm,
                    null,
                    null,
                    BillPaymentConstants.MSG_NOTHING_TO_PAY,
                    MessageSeverity.ERROR,
                    false,
                    false,
                    false,
                    BillPaymentConstants.FIELD_ACCT_ID,
                    List.of(new ScreenFieldError(
                            BillPaymentConstants.FIELD_ACCT_ID,
                            BillPaymentConstants.MSG_NOTHING_TO_PAY,
                            "NOTHING_TO_PAY")));
        }

        // 6. If not yet confirmed, prompt for confirmation (COBIL00C.cbl lines 236-240)
        if (!confirmPay) {
            return new BillPaymentResult(
                    Outcome.CONFIRMATION_REQUIRED,
                    rawAcctId,
                    currBal,
                    formattedBal,
                    "",
                    null,
                    null,
                    BillPaymentConstants.MSG_CONFIRM_PAYMENT,
                    MessageSeverity.INFO,
                    false,
                    false,
                    true,
                    BillPaymentConstants.FIELD_CONFIRM,
                    List.of());
        }

        // 7. Confirmed payment: lookup CARDXREF (CXACAIX), generate next tran_id, insert TRANSACT, zero ACCTDAT.CURR_BAL
        Optional<CardXrefEntity> xrefOpt = cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(acctIdNum);
        if (xrefOpt.isEmpty()) {
            return notFoundError(rawAcctId, rawConfirm);
        }

        String nextTranId = computeNextTransactionId();
        if (transactionRepository.existsById(nextTranId)) {
            return new BillPaymentResult(
                    Outcome.DUPLICATE_TRANSACTION,
                    rawAcctId,
                    currBal,
                    formattedBal,
                    rawConfirm,
                    null,
                    null,
                    BillPaymentConstants.MSG_TRAN_ID_EXISTS,
                    MessageSeverity.ERROR,
                    false,
                    false,
                    false,
                    BillPaymentConstants.FIELD_ACCT_ID,
                    List.of(new ScreenFieldError(
                            BillPaymentConstants.FIELD_ACCT_ID,
                            BillPaymentConstants.MSG_TRAN_ID_EXISTS,
                            "TRAN_ID_EXISTS")));
        }

        String timestamp = clock.formattedTimestamp();
        TransactionEntity tran = new TransactionEntity();
        tran.setTranId(nextTranId);
        tran.setTranTypeCd(BillPaymentConstants.BILL_PAY_TRAN_TYPE_CD);
        tran.setTranCatCd(BillPaymentConstants.BILL_PAY_TRAN_CAT_CD);
        tran.setTranSource(BillPaymentConstants.BILL_PAY_TRAN_SOURCE);
        tran.setTranDesc(BillPaymentConstants.BILL_PAY_TRAN_DESC);
        tran.setTranAmt(currBal);
        tran.setTranCardNum(xrefOpt.get().getCardNum());
        tran.setTranMerchantId(BillPaymentConstants.BILL_PAY_MERCHANT_ID);
        tran.setTranMerchantName(BillPaymentConstants.BILL_PAY_MERCHANT_NAME);
        tran.setTranMerchantCity(BillPaymentConstants.BILL_PAY_MERCHANT_CITY);
        tran.setTranMerchantZip(BillPaymentConstants.BILL_PAY_MERCHANT_ZIP);
        tran.setTranOrigTs(timestamp);
        tran.setTranProcTs(timestamp);

        transactionRepository.save(tran);

        account.setCurrBal(currBal.subtract(tran.getTranAmt()).setScale(2, RoundingMode.HALF_UP));
        accountRepository.save(account);

        return new BillPaymentResult(
                Outcome.PAYMENT_SUCCESS,
                "",
                null,
                "",
                "",
                nextTranId,
                currBal,
                BillPaymentConstants.paymentSuccessMessage(nextTranId),
                MessageSeverity.SUCCESS,
                true,
                true,
                false,
                BillPaymentConstants.FIELD_ACCT_ID,
                List.of());
    }

    private String computeNextTransactionId() {
        BigInteger highest = transactionRepository.findTopByOrderByTranIdDesc()
                .map(TransactionEntity::getTranId)
                .map(String::trim)
                .filter(id -> !id.isEmpty())
                .map(BigInteger::new)
                .orElse(BigInteger.ZERO);
        BigInteger next = highest.add(BigInteger.ONE);
        String digits = next.toString();
        if (digits.length() >= BillPaymentConstants.TRAN_ID_LENGTH) {
            return digits;
        }
        return "0".repeat(BillPaymentConstants.TRAN_ID_LENGTH - digits.length()) + digits;
    }

    private BillPaymentResult validationError(
            String acctId,
            BigDecimal balance,
            String confirm,
            String message,
            String focusField,
            String code) {
        return new BillPaymentResult(
                Outcome.VALIDATION_ERROR,
                acctId,
                balance,
                formatBalance(balance),
                confirm,
                null,
                null,
                message,
                MessageSeverity.ERROR,
                false,
                false,
                false,
                focusField,
                List.of(new ScreenFieldError(focusField, message, code)));
    }

    private BillPaymentResult notFoundError(String acctId, String confirm) {
        return new BillPaymentResult(
                Outcome.NOT_FOUND,
                acctId,
                null,
                "",
                confirm,
                null,
                null,
                BillPaymentConstants.MSG_ACCT_NOT_FOUND,
                MessageSeverity.ERROR,
                false,
                false,
                false,
                BillPaymentConstants.FIELD_ACCT_ID,
                List.of(new ScreenFieldError(
                        BillPaymentConstants.FIELD_ACCT_ID,
                        BillPaymentConstants.MSG_ACCT_NOT_FOUND,
                        "ACCT_NOT_FOUND")));
    }
}
