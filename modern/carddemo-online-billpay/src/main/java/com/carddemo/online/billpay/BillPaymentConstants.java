package com.carddemo.online.billpay;

import com.carddemo.common.CardDemoConstants;

/**
 * Constants and exact COBOL messages ported from {@code COBIL00C.cbl} and {@code COBIL00.bms}.
 */
public final class BillPaymentConstants {

    private BillPaymentConstants() {
    }

    public static final String PGM_NAME = "COBIL00C";
    public static final String TRAN_ID = CardDemoConstants.TRAN_BILL_PAY;
    public static final String MAP_NAME = "COBIL0A";
    public static final String MAPSET_NAME = "COBIL00";
    public static final String SCREEN_TITLE = "Bill Payment";

    public static final int ACCT_ID_LENGTH = 11;
    public static final int TRAN_ID_LENGTH = 16;

    // Bill-payment TRANSACT record constants (COBIL00C.cbl lines 220-229)
    public static final String BILL_PAY_TRAN_TYPE_CD = "02";
    public static final int BILL_PAY_TRAN_CAT_CD = 2;
    public static final String BILL_PAY_TRAN_SOURCE = "POS TERM";
    public static final String BILL_PAY_TRAN_DESC = "BILL PAYMENT - ONLINE";
    public static final long BILL_PAY_MERCHANT_ID = 999_999_999L;
    public static final String BILL_PAY_MERCHANT_NAME = "BILL PAYMENT";
    public static final String BILL_PAY_MERCHANT_CITY = "N/A";
    public static final String BILL_PAY_MERCHANT_ZIP = "N/A";

    // Exact COBOL screen messages (COBIL00C.cbl)
    public static final String MSG_ACCT_ID_EMPTY = "Acct ID can NOT be empty...";
    public static final String MSG_ACCT_ID_INVALID = "Account ID must be a 11 digit number...";
    public static final String MSG_ACCT_NOT_FOUND = "Account ID NOT found...";
    public static final String MSG_NOTHING_TO_PAY = "You have nothing to pay...";
    public static final String MSG_CONFIRM_PAYMENT = "Confirm to make a bill payment...";
    public static final String MSG_INVALID_CONFIRM = "Invalid value. Valid values are (Y/N)...";
    public static final String MSG_TRAN_ID_EXISTS = "Tran ID already exist...";
    public static final String MSG_UNABLE_LOOKUP_ACCT = "Unable to lookup Account...";
    public static final String MSG_UNABLE_UPDATE_ACCT = "Unable to Update Account...";
    public static final String MSG_UNABLE_LOOKUP_XREF = "Unable to lookup XREF AIX file...";
    public static final String MSG_UNABLE_LOOKUP_TRAN = "Unable to lookup Transaction...";
    public static final String MSG_UNABLE_ADD_TRAN = "Unable to Add Bill pay Transaction...";

    public static final String FIELD_ACCT_ID = "acctId";
    public static final String FIELD_CONFIRM = "confirm";

    public static String paymentSuccessMessage(String transactionId) {
        return "Payment successful. Your Transaction ID is " + transactionId + ".";
    }
}
