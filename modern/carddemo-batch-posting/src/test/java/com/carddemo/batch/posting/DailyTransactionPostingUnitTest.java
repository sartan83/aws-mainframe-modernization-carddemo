package com.carddemo.batch.posting;

import com.carddemo.batch.posting.io.FixedWidthRecordIo;
import com.carddemo.batch.posting.model.PostTranResult;
import com.carddemo.batch.posting.model.RejectReason;
import com.carddemo.batch.posting.model.RejectedTransaction;
import com.carddemo.batch.posting.service.DailyTransactionPostingService;
import com.carddemo.common.CardDemoClock;
import com.carddemo.data.codec.AccountRecordCodec;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.TransactionCategoryBalanceRecordCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.entity.TransactionEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DailyTransactionPostingUnitTest {

    private static final CardDemoClock FIXED_CLOCK =
            CardDemoClock.fixed(LocalDateTime.of(2022, 7, 19, 12, 0, 0), ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    @Test
    void validatesAllRejectCodesAndOverwriteOrder() throws Exception {
        // Card 1000... -> Account 1 (creditLimit=500, currCycCredit=100, currCycDebit=-50, exp=2025-12-31)
        // Card 2000... -> Account 2 (missing from ACCTFILE -> 101)
        // Card 9999... -> missing from XREFFILE -> 100
        Path xrefFile = tempDir.resolve("cardxref.txt");
        FixedWidthRecordIo.writeLineSequential(xrefFile, List.of(
                CardXrefRecordCodec.formatAscii(new CardXrefEntity("1000000000000001", 1L, 1L)),
                CardXrefRecordCodec.formatAscii(new CardXrefEntity("2000000000000002", 2L, 2L))
        ), CardXrefRecordCodec.RECORD_LENGTH);

        AccountEntity acct1 = new AccountEntity();
        acct1.setAcctId(1L);
        acct1.setActiveStatus("Y");
        acct1.setCurrBal(new BigDecimal("100.00"));
        acct1.setCreditLimit(new BigDecimal("500.00"));
        acct1.setCashCreditLimit(new BigDecimal("100.00"));
        acct1.setOpenDate("2020-01-01");
        acct1.setExpirationDate("2025-12-31");
        acct1.setReissueDate("2025-12-31");
        acct1.setCurrCycCredit(new BigDecimal("100.00"));
        acct1.setCurrCycDebit(new BigDecimal("-50.00"));
        acct1.setAddrZip("10001");
        acct1.setGroupId("A000000000");

        Path acctFile = tempDir.resolve("acctdata.txt");
        FixedWidthRecordIo.writeLineSequential(
                acctFile, List.of(AccountRecordCodec.formatAscii(acct1)), AccountRecordCodec.RECORD_LENGTH);

        Path tcatFile = tempDir.resolve("tcatbal.txt");
        FixedWidthRecordIo.writeLineSequential(tcatFile, List.of(
                TransactionCategoryBalanceRecordCodec.formatAscii(
                        new TransactionCategoryBalanceEntity(1L, "01", 1, new BigDecimal("25.00")))
        ), TransactionCategoryBalanceRecordCodec.RECORD_LENGTH);

        // 1. Valid positive purchase: tempBal = 100 - (-50) + 100 = 250 <= 500 -> POSTED
        TransactionEntity tValidPos = makeTran("0000000000000001", "01", 1, "100.00", "1000000000000001", "2022-06-10 10:00:00.000000");
        // 2. Valid negative credit (new tcatbal key 03/0001): tempBal = 200 - (-50) + (-20) = 230 <= 500 -> POSTED
        TransactionEntity tValidNeg = makeTran("0000000000000002", "03", 1, "-20.00", "1000000000000001", "2022-06-10 10:05:00.000000");
        // 3. Invalid card -> 100
        TransactionEntity tBadCard = makeTran("0000000000000003", "01", 1, "10.00", "9999999999999999", "2022-06-10 10:10:00.000000");
        // 4. Missing account -> 101
        TransactionEntity tBadAcct = makeTran("0000000000000004", "01", 1, "10.00", "2000000000000002", "2022-06-10 10:15:00.000000");
        // 5. Overlimit -> 102 (currCycCredit=200, currCycDebit=-70 => 200 - (-70) + 250 = 520 > 500)
        TransactionEntity tOverlimit = makeTran("0000000000000005", "01", 1, "250.00", "1000000000000001", "2022-06-10 10:20:00.000000");
        // 6. Expired -> 103
        TransactionEntity tExpired = makeTran("0000000000000006", "01", 1, "10.00", "1000000000000001", "2026-01-01 10:25:00.000000");
        // 7. Both overlimit AND expired -> COBOL overwrites 102 with 103
        TransactionEntity tBoth = makeTran("0000000000000007", "01", 1, "400.00", "1000000000000001", "2026-06-01 10:30:00.000000");
        // 8. LOW-VALUES placeholder line (DALYTRAN.PS.INIT) -> skipped
        String lowValuesLine = "\u0000".repeat(350);

        Path dailyFile = tempDir.resolve("dailytran.txt");
        FixedWidthRecordIo.writeLineSequential(dailyFile, List.of(
                TransactionRecordCodec.formatAscii(tValidPos),
                TransactionRecordCodec.formatAscii(tValidNeg),
                TransactionRecordCodec.formatAscii(tBadCard),
                TransactionRecordCodec.formatAscii(tBadAcct),
                TransactionRecordCodec.formatAscii(tOverlimit),
                TransactionRecordCodec.formatAscii(tExpired),
                TransactionRecordCodec.formatAscii(tBoth),
                lowValuesLine
        ), TransactionRecordCodec.RECORD_LENGTH);

        Path tranOut = tempDir.resolve("TRANFILE.txt");
        Path rejsOut = tempDir.resolve("DALYREJS.seq");
        Path acctOut = tempDir.resolve("ACCTFILE.txt");
        Path tcatOut = tempDir.resolve("TCATBALF.txt");

        PostTranResult result = DailyTransactionPostingService.postDailyTransactionsFileMode(
                dailyFile, xrefFile, acctFile, tcatFile, tranOut, rejsOut, acctOut, tcatOut, FIXED_CLOCK);

        assertEquals(7, result.processedCount());
        assertEquals(2, result.postedCount());
        assertEquals(5, result.rejectedCount());
        assertEquals(4, result.returnCode());

        assertEquals(RejectReason.INVALID_CARD_NUMBER.code(), result.rejectedTransactions().get(0).failReasonCode());
        assertEquals(RejectReason.ACCOUNT_NOT_FOUND.code(), result.rejectedTransactions().get(1).failReasonCode());
        assertEquals(RejectReason.OVERLIMIT_TRANSACTION.code(), result.rejectedTransactions().get(2).failReasonCode());
        assertEquals(RejectReason.AFTER_ACCOUNT_EXPIRATION.code(), result.rejectedTransactions().get(3).failReasonCode());
        assertEquals(RejectReason.AFTER_ACCOUNT_EXPIRATION.code(), result.rejectedTransactions().get(4).failReasonCode());

        // Verify DALYREJS fixed-width 430-byte records
        byte[] rejsBytes = Files.readAllBytes(rejsOut);
        assertEquals(5 * RejectedTransaction.RECORD_LENGTH, rejsBytes.length);
        String firstRej = new String(rejsBytes, 0, 430, StandardCharsets.ISO_8859_1);
        assertEquals("0100INVALID CARD NUMBER FOUND", firstRej.substring(350, 379));

        // Verify posted transactions have DB2 timestamp format
        List<String> postedLines = FixedWidthRecordIo.readRecords(tranOut, TransactionRecordCodec.RECORD_LENGTH);
        assertEquals(2, postedLines.size());
        TransactionEntity posted1 = TransactionRecordCodec.parseAscii(postedLines.get(0));
        assertEquals("2022-07-19-12.00.00.000000", posted1.getTranProcTs());

        // Verify updated account balances: currBal = 100 + 100 - 20 = 180, credit = 200, debit = -70
        AccountEntity updatedAcct = AccountRecordCodec.parseAscii(
                FixedWidthRecordIo.readRecords(acctOut, AccountRecordCodec.RECORD_LENGTH).getFirst());
        assertEquals(new BigDecimal("180.00"), updatedAcct.getCurrBal());
        assertEquals(new BigDecimal("200.00"), updatedAcct.getCurrCycCredit());
        assertEquals(new BigDecimal("-70.00"), updatedAcct.getCurrCycDebit());

        // Verify tcatbalf upserts (01/0001 updated to 125.00; 03/0001 created with -20.00)
        List<String> tcatLines = FixedWidthRecordIo.readRecords(tcatOut, TransactionCategoryBalanceRecordCodec.RECORD_LENGTH);
        assertEquals(2, tcatLines.size());
        assertEquals(new BigDecimal("125.00"), TransactionCategoryBalanceRecordCodec.parseAscii(tcatLines.get(0)).getTranCatBal());
        assertEquals(new BigDecimal("-20.00"), TransactionCategoryBalanceRecordCodec.parseAscii(tcatLines.get(1)).getTranCatBal());
    }

    @Test
    void returnsCodeZeroWhenNoTransactionsRejected() throws Exception {
        Path xrefFile = tempDir.resolve("cardxref.txt");
        FixedWidthRecordIo.writeLineSequential(xrefFile, List.of(
                CardXrefRecordCodec.formatAscii(new CardXrefEntity("1000000000000001", 1L, 1L))
        ), CardXrefRecordCodec.RECORD_LENGTH);

        AccountEntity acct = new AccountEntity();
        acct.setAcctId(1L);
        acct.setActiveStatus("Y");
        acct.setCurrBal(new BigDecimal("0.00"));
        acct.setCreditLimit(new BigDecimal("1000.00"));
        acct.setCashCreditLimit(new BigDecimal("200.00"));
        acct.setExpirationDate("2030-12-31");
        Path acctFile = tempDir.resolve("acctdata.txt");
        FixedWidthRecordIo.writeLineSequential(
                acctFile, List.of(AccountRecordCodec.formatAscii(acct)), AccountRecordCodec.RECORD_LENGTH);

        Path tcatFile = tempDir.resolve("tcatbal.txt");
        Files.writeString(tcatFile, "");

        Path dailyFile = tempDir.resolve("dailytran.txt");
        FixedWidthRecordIo.writeLineSequential(dailyFile, List.of(
                TransactionRecordCodec.formatAscii(
                        makeTran("0000000000000010", "01", 1, "50.00", "1000000000000001", "2022-06-10 10:00:00.000000"))
        ), TransactionRecordCodec.RECORD_LENGTH);

        Path rejsOut = tempDir.resolve("DALYREJS.seq");
        PostTranResult result = DailyTransactionPostingService.postDailyTransactionsFileMode(
                dailyFile, xrefFile, acctFile, tcatFile, null, rejsOut, null, null, FIXED_CLOCK);

        assertEquals(1, result.processedCount());
        assertEquals(1, result.postedCount());
        assertEquals(0, result.rejectedCount());
        assertEquals(0, result.returnCode());
        assertEquals(0L, Files.size(rejsOut));
    }

    private static TransactionEntity makeTran(
            String id, String typeCd, int catCd, String amt, String cardNum, String origTs) {
        TransactionEntity t = new TransactionEntity();
        t.setTranId(id);
        t.setTranTypeCd(typeCd);
        t.setTranCatCd(catCd);
        t.setTranSource("POS TERM");
        t.setTranDesc("Test transaction");
        t.setTranAmt(new BigDecimal(amt));
        t.setTranMerchantId(800000000L);
        t.setTranMerchantName("Test Merchant");
        t.setTranMerchantCity("Test City");
        t.setTranMerchantZip("10001");
        t.setTranCardNum(cardNum);
        t.setTranOrigTs(origTs);
        t.setTranProcTs("");
        return t;
    }
}
