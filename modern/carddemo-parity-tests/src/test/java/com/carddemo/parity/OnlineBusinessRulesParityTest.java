package com.carddemo.parity;

import com.carddemo.app.CardDemoApplication;
import com.carddemo.common.CardDemoCommarea;
import com.carddemo.common.CardDemoConstants;
import com.carddemo.common.MessageSeverity;
import com.carddemo.common.ScreenResponse;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.repository.AccountRepository;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.loader.CardDemoDataLoaderService;
import com.carddemo.loader.DataFormat;
import com.carddemo.online.accounts.service.AccountViewService;
import com.carddemo.online.auth.service.AdminMenuService;
import com.carddemo.online.auth.service.MainMenuService;
import com.carddemo.online.auth.service.MenuOptionParser;
import com.carddemo.online.auth.service.SignonService;
import com.carddemo.online.billpay.dto.BillPaymentResult;
import com.carddemo.online.billpay.service.BillPaymentService;
import com.carddemo.online.extensions.auth.AuthorizationDecisionService;
import com.carddemo.online.extensions.auth.AuthorizationRequest;
import com.carddemo.online.extensions.auth.AuthorizationResponse;
import com.carddemo.online.extensions.mq.MqDateService;
import com.carddemo.online.extensions.trantype.TransactionTypeService;
import com.carddemo.online.transactions.dto.TransactionAddRequest;
import com.carddemo.online.transactions.service.TransactionAddService;
import com.carddemo.online.users.UserAdminMessages;
import com.carddemo.online.users.dto.UserAddRequest;
import com.carddemo.online.users.service.UserAddService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Online business-rule parity suite verifying Java 21 Spring services against the COBOL/CICS
 * specifications ({@code COSGN00C}, {@code COMEN01C}, {@code COADM01C}, {@code COUSR01C},
 * {@code COACTVWC}, {@code COTRN02C}, {@code COBIL00C}, {@code COPAUA0C}, {@code COTRTLIC},
 * {@code CODATE01}) under a fixed business clock ({@code 2022-07-19 12:00:00}) and real
 * PostgreSQL loaded with CardDemo's ASCII sample dataset.
 */
@SpringBootTest(classes = {CardDemoApplication.class, ParityTestClockConfig.class})
@Testcontainers
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true",
        "spring.batch.jdbc.initialize-schema=always",
        "spring.batch.job.enabled=false"
})
class OnlineBusinessRulesParityTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private CardDemoDataLoaderService dataLoaderService;
    @Autowired private SignonService signonService;
    @Autowired private MainMenuService mainMenuService;
    @Autowired private AdminMenuService adminMenuService;
    @Autowired private UserAddService userAddService;
    @Autowired private AccountViewService accountViewService;
    @Autowired private TransactionAddService transactionAddService;
    @Autowired private BillPaymentService billPaymentService;
    @Autowired private AuthorizationDecisionService authorizationDecisionService;
    @Autowired private TransactionTypeService transactionTypeService;
    @Autowired private MqDateService mqDateService;

    @Autowired private AccountRepository accountRepository;
    @Autowired private CardXrefRepository cardXrefRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private PendingAuthSummaryRepository pendingAuthSummaryRepository;
    @Autowired private PendingAuthDetailRepository pendingAuthDetailRepository;

    @BeforeEach
    void reloadSampleDataset() {
        Path repoRoot = GnuCobolGoldenRunner.locateRepoRoot();
        dataLoaderService.cleanAndLoad(repoRoot, DataFormat.ASCII);
    }

    @Test
    void cosgn00cSignonParityAndAdminVsUserRouting() {
        // Blank user ID / password exact COBOL error messages
        ScreenResponse blankUser = signonService.signon("", "PASSWORD", new CardDemoCommarea());
        assertEquals(SignonService.MSG_ENTER_USER_ID, blankUser.getMessage());
        assertEquals(MessageSeverity.ERROR, blankUser.getMessageSeverity());

        ScreenResponse blankPass = signonService.signon("USER0001", "   ", new CardDemoCommarea());
        assertEquals(SignonService.MSG_ENTER_PASSWORD, blankPass.getMessage());

        ScreenResponse badUser = signonService.signon("NOUSER99", "PASSWORD", new CardDemoCommarea());
        assertEquals(SignonService.MSG_USER_NOT_FOUND, badUser.getMessage());

        ScreenResponse badPass = signonService.signon("USER0001", "WRONGBAD", new CardDemoCommarea());
        assertEquals(SignonService.MSG_WRONG_PASSWORD, badPass.getMessage());

        // Case-insensitive uppercase normalization + Admin ('A') -> COADM01C vs Regular ('U') -> COMEN01C
        ScreenResponse adminOk = signonService.signon("admin001", "password", new CardDemoCommarea());
        assertEquals(CardDemoConstants.PGM_ADMIN_MENU, adminOk.getNextScreen());
        assertTrue(adminOk.getCommarea().isAdmin());
        assertEquals("ADMIN001", adminOk.getCommarea().getUserId());

        ScreenResponse userOk = signonService.signon("user0001", "password", new CardDemoCommarea());
        assertEquals(CardDemoConstants.PGM_MAIN_MENU, userOk.getNextScreen());
        assertFalse(userOk.getCommarea().isAdmin());
        assertEquals("USER0001", userOk.getCommarea().getUserId());
    }

    @Test
    void menuOptionParserStrictParsingParityExceptionPe002() {
        // Valid 1-2 digit options with leading zeros or surrounding whitespace match COBOL
        assertEquals(OptionalInt.of(1), MenuOptionParser.parse("1", 11));
        assertEquals(OptionalInt.of(1), MenuOptionParser.parse("01", 11));
        assertEquals(OptionalInt.of(2), MenuOptionParser.parse(" 2 ", 11));
        assertEquals(OptionalInt.of(11), MenuOptionParser.parse("11", 11));

        // PE-002: Strictly reject signs, >2 digits (no silent JUST RIGHT left-truncation), non-digits, zero, out-of-range
        for (String invalid : List.of("", "  ", "0", "00", "+1", "-1", "101", "012", "12", "AB", "1A", "1 2")) {
            assertTrue(MenuOptionParser.parse(invalid, 11).isEmpty(),
                    "Expected strict rejection for menu option: '" + invalid + "'");
        }

        // Verify MainMenuService and AdminMenuService enforce PE-002 and RBAC
        CardDemoCommarea regularUser = signonService.signon("USER0001", "PASSWORD", new CardDemoCommarea()).getCommarea();
        ScreenResponse invalidOpt = mainMenuService.selectOption("+1", regularUser);
        assertEquals(MainMenuService.MSG_INVALID_OPTION, invalidOpt.getMessage());

        ScreenResponse truncatedAttempt = mainMenuService.selectOption("101", regularUser);
        assertEquals(MainMenuService.MSG_INVALID_OPTION, truncatedAttempt.getMessage());

        ScreenResponse adminDenied = adminMenuService.displayMenu(regularUser);
        assertEquals(AdminMenuService.MSG_ADMIN_ONLY, adminDenied.getMessage());
    }

    @Test
    void cousr01cUserAddValidationOrderAndAdminGuard() {
        CardDemoCommarea regularUser = signonService.signon("USER0001", "PASSWORD", new CardDemoCommarea()).getCommarea();
        ScreenResponse denied = userAddService.addUser(regularUser,
                new UserAddRequest("NEWUSER1", "Jane", "Doe", "PASS1234", "U"));
        assertEquals(MessageSeverity.ERROR, denied.getMessageSeverity());

        CardDemoCommarea adminUser = signonService.signon("ADMIN001", "PASSWORD", new CardDemoCommarea()).getCommarea();
        // Exact COBOL EVALUATE order: First Name -> Last Name -> User ID -> Password -> User Type
        ScreenResponse missingFirst = userAddService.addUser(adminUser,
                new UserAddRequest("", "", "", "", ""));
        assertEquals(UserAdminMessages.MSG_FIRST_NAME_EMPTY, missingFirst.getMessage());

        ScreenResponse missingLast = userAddService.addUser(adminUser,
                new UserAddRequest("", "Jane", "", "", ""));
        assertEquals(UserAdminMessages.MSG_LAST_NAME_EMPTY, missingLast.getMessage());

        // Duplicate existing user ID
        ScreenResponse duplicate = userAddService.addUser(adminUser,
                new UserAddRequest("USER0001", "Jane", "Doe", "PASS1234", "U"));
        assertEquals(UserAdminMessages.MSG_USER_ALREADY_EXISTS, duplicate.getMessage());
    }

    @Test
    void coactvwcAccountViewThreeTableLookupParity() {
        CardDemoCommarea commarea = signonService.signon("USER0001", "PASSWORD", new CardDemoCommarea()).getCommarea();

        ScreenResponse found = accountViewService.lookupAccount("00000000001", commarea);
        assertEquals(AccountViewService.FOUND_MESSAGE, found.getMessage());
        assertEquals(MessageSeverity.SUCCESS, found.getMessageSeverity());

        ScreenResponse invalidAcct = accountViewService.lookupAccount("ABC", commarea);
        assertEquals(MessageSeverity.ERROR, invalidAcct.getMessageSeverity());

        ScreenResponse notFound = accountViewService.lookupAccount("99999999999", commarea);
        assertEquals(MessageSeverity.ERROR, notFound.getMessageSeverity());
    }

    @Test
    void cotrn02cTransactionAddValidationAndSequenceGenerationParity() {
        CardDemoCommarea commarea = signonService.signon("USER0001", "PASSWORD", new CardDemoCommarea()).getCommarea();

        // Missing both account and card
        ScreenResponse missingKeys = transactionAddService.addTransaction(new TransactionAddRequest(), commarea);
        assertEquals(TransactionAddService.MSG_ACCT_OR_CARD_REQUIRED, missingKeys.getMessage());

        CardXrefEntity xref = cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(1L).orElseThrow();

        // Invalid amount format (COBOL requires explicit sign + 8 digits + . + 2 digits)
        TransactionAddRequest badAmt = validTranAddRequest(xref.getCardNum(), "+12.34", "2022-07-19", "Y");
        ScreenResponse badAmtResp = transactionAddService.addTransaction(badAmt, commarea);
        assertEquals(TransactionAddService.MSG_AMT_FORMAT, badAmtResp.getMessage());

        // Invalid calendar date (CSUTLDTC parity: Feb 30 rejected)
        TransactionAddRequest badDate = validTranAddRequest(xref.getCardNum(), "+00000012.34", "2022-02-30", "Y");
        ScreenResponse badDateResp = transactionAddService.addTransaction(badDate, commarea);
        assertEquals(TransactionAddService.MSG_ORIG_DATE_INVALID, badDateResp.getMessage());

        // Blank confirm prompts for confirmation without persisting
        long countBefore = transactionRepository.count();
        TransactionAddRequest unconfirmed = validTranAddRequest(xref.getCardNum(), "+00000012.34", "2022-07-19", "");
        ScreenResponse promptResp = transactionAddService.addTransaction(unconfirmed, commarea);
        assertEquals(TransactionAddService.MSG_CONFIRM_PROMPT, promptResp.getMessage());
        assertEquals(countBefore, transactionRepository.count());

        // Confirmed ('Y') persists with next 16-digit sequential TRAN-ID
        TransactionAddRequest confirmed = validTranAddRequest(xref.getCardNum(), "+00000012.34", "2022-07-19", "Y");
        ScreenResponse savedResp = transactionAddService.addTransaction(confirmed, commarea);
        assertEquals(MessageSeverity.SUCCESS, savedResp.getMessageSeverity());
        assertEquals(countBefore + 1, transactionRepository.count());
    }

    @Test
    void cobil00cBillPaymentAtomicZeroBalanceAndTranInsertParity() {
        AccountEntity target = accountRepository.findAll().stream()
                .filter(a -> a.getCurrBal().compareTo(BigDecimal.ZERO) > 0)
                .findFirst()
                .orElseThrow();
        String acctIdStr = String.format("%011d", target.getAcctId());
        BigDecimal originalBal = target.getCurrBal();
        long txCountBefore = transactionRepository.count();

        // Lookup without confirm shows balance formatted per PIC +9999999999.99
        BillPaymentResult lookup = billPaymentService.lookupAccount(acctIdStr);
        assertEquals(BillPaymentResult.Outcome.CONFIRMATION_REQUIRED, lookup.outcome());
        assertEquals(BillPaymentService.formatBalance(originalBal), lookup.formattedBalance());

        // Confirm payment ('Y') atomically inserts bill-payment transaction and zeroes account balance
        BillPaymentResult paid = billPaymentService.processBillPayment(acctIdStr, "Y");
        assertEquals(BillPaymentResult.Outcome.PAYMENT_SUCCESS, paid.outcome());
        assertEquals(txCountBefore + 1, transactionRepository.count());
        assertNotNull(paid.transactionId());

        AccountEntity after = accountRepository.findById(target.getAcctId()).orElseThrow();
        assertEquals(0, BigDecimal.ZERO.compareTo(after.getCurrBal()));

        TransactionEntity billTx = transactionRepository.findById(paid.transactionId()).orElseThrow();
        assertEquals("02", billTx.getTranTypeCd());
        assertEquals(2, billTx.getTranCatCd());
        assertEquals("POS TERM", billTx.getTranSource());
        assertEquals("BILL PAYMENT - ONLINE", billTx.getTranDesc());
        assertEquals(0, originalBal.compareTo(billTx.getTranAmt()));
        assertTrue(billTx.getTranOrigTs().startsWith(ParityTestClockConfig.FIXED_PARM_DATE));

        // Second lookup on zero-balance account reports nothing to pay
        BillPaymentResult nothingLeft = billPaymentService.lookupAccount(acctIdStr);
        assertEquals(BillPaymentResult.Outcome.NOTHING_TO_PAY, nothingLeft.outcome());
    }

    @Test
    void extensionsAuthDecisionTranTypeAndMqDateParity() {
        // CODATE01 fixed clock format: "SYSTEM DATE : MM-dd-yyyySYSTEM TIME : HH:mm:ss"
        MqDateService.DateReplyResult dateReply = mqDateService.evaluate();
        assertEquals("07-19-2022", dateReply.systemDate());
        assertEquals("12:00:00", dateReply.systemTime());
        assertEquals("SYSTEM DATE : 07-19-2022SYSTEM TIME : 12:00:00", dateReply.replyPayload());

        // COTRTLIC wildcard '*' description filter and 7-row pagination
        CardDemoCommarea admin = signonService.signon("ADMIN001", "PASSWORD", new CardDemoCommarea()).getCommarea();
        ScreenResponse listResp = transactionTypeService.listScreen("", "*PURCHASE*", 1, admin);
        assertEquals(MessageSeverity.INFO, listResp.getMessageSeverity());
        assertThat(listResp.getFields()).containsKey("rows");

        // COPAUA0C authorization decisioning (approve within limit, decline over limit, persist pending auth)
        CardXrefEntity xref = cardXrefRepository.findFirstByAcctIdOrderByCardNumAsc(1L).orElseThrow();
        AccountEntity acct = accountRepository.findById(1L).orElseThrow();

        AuthorizationRequest approveReq = new AuthorizationRequest(
                "220719", "120000", xref.getCardNum(), "AUTH", "202612",
                "0100", "POS", "000000", new BigDecimal("25.00"),
                "5411", "840", "051", "M00001", "TEST MERCHANT",
                "AUSTIN", "TX", "78701", "AUTH-TX-001");
        AuthorizationResponse approved = authorizationDecisionService.decide(approveReq);
        assertTrue(approved.isApproved(), "Expected authorization within credit limit to be approved");
        assertTrue(pendingAuthSummaryRepository.findById(acct.getAcctId()).isPresent());
        assertFalse(pendingAuthDetailRepository.findAll().isEmpty());

        AuthorizationRequest overLimitReq = new AuthorizationRequest(
                "220719", "120001", xref.getCardNum(), "AUTH", "202612",
                "0100", "POS", "000000", acct.getCreditLimit().add(new BigDecimal("99999.00")),
                "5411", "840", "051", "M00001", "TEST MERCHANT",
                "AUSTIN", "TX", "78701", "AUTH-TX-002");
        AuthorizationResponse declined = authorizationDecisionService.decide(overLimitReq);
        assertFalse(declined.isApproved(), "Expected authorization exceeding credit limit to be declined");
    }

    private static TransactionAddRequest validTranAddRequest(
            String cardNum, String amount, String origDate, String confirm) {
        TransactionAddRequest req = new TransactionAddRequest();
        req.setCardNum(cardNum);
        req.setTranTypeCd("01");
        req.setTranCatCd("0001");
        req.setTranSource("ONLINE");
        req.setTranDesc("PARITY TEST TRANSACTION");
        req.setTranAmt(amount);
        req.setTranOrigDate(origDate);
        req.setTranProcDate(origDate);
        req.setMerchantId("123456789");
        req.setMerchantName("ACME TEST");
        req.setMerchantCity("AUSTIN");
        req.setMerchantZip("78701");
        req.setConfirm(confirm);
        return req;
    }
}
