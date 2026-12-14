package com.carddemo.data.codec;

import com.carddemo.data.entity.AccountEntity;
import com.carddemo.data.entity.CardEntity;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.CustomerEntity;
import com.carddemo.data.entity.DisclosureGroupEntity;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.entity.TransactionCategoryBalanceEntity;
import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.entity.TransactionTypeEntity;
import com.carddemo.data.entity.UserSecurityEntity;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CopybookRecordCodecsTest {

    private static Path repoRoot() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.isDirectory(p.resolve("app/data/ASCII"))) {
            p = p.getParent();
        }
        assertNotNull(p, "Could not locate repository root containing app/data/ASCII");
        return p;
    }

    @Test
    void parseAndRoundTripAllAsciiSampleFiles() throws IOException {
        Path asciiDir = repoRoot().resolve("app/data/ASCII");

        List<String> acctLines = Files.readAllLines(asciiDir.resolve("acctdata.txt"));
        assertEquals(50, acctLines.size());
        for (String line : acctLines) {
            AccountEntity e = AccountRecordCodec.parseAscii(line);
            assertEquals(line, AccountRecordCodec.formatAscii(e));
        }
        AccountEntity firstAcct = AccountRecordCodec.parseAscii(acctLines.get(0));
        assertEquals(1L, firstAcct.getAcctId());
        assertEquals("Y", firstAcct.getActiveStatus());
        assertEquals(new BigDecimal("194.00"), firstAcct.getCurrBal());

        List<String> cardLines = Files.readAllLines(asciiDir.resolve("carddata.txt"));
        assertEquals(50, cardLines.size());
        for (String line : cardLines) {
            CardEntity e = CardRecordCodec.parseAscii(line);
            assertEquals(line, CardRecordCodec.formatAscii(e));
        }

        List<String> xrefLines = Files.readAllLines(asciiDir.resolve("cardxref.txt"));
        assertEquals(50, xrefLines.size());
        for (String line : xrefLines) {
            CardXrefEntity e = CardXrefRecordCodec.parseAscii(line);
            assertEquals(line, CardXrefRecordCodec.formatAscii(e).substring(0, 36));
        }

        List<String> custLines = Files.readAllLines(asciiDir.resolve("custdata.txt"));
        assertEquals(50, custLines.size());
        for (String line : custLines) {
            CustomerEntity e = CustomerRecordCodec.parseAscii(line);
            assertEquals(line, CustomerRecordCodec.formatAscii(e));
        }

        List<String> tranLines = Files.readAllLines(asciiDir.resolve("dailytran.txt"));
        assertEquals(300, tranLines.size());
        for (String line : tranLines) {
            TransactionEntity e = TransactionRecordCodec.parseAscii(line);
            assertEquals(line, TransactionRecordCodec.formatAscii(e));
        }

        List<String> discLines = Files.readAllLines(asciiDir.resolve("discgrp.txt"));
        assertEquals(51, discLines.size());
        for (String line : discLines) {
            DisclosureGroupEntity e = DisclosureGroupRecordCodec.parseAscii(line);
            assertEquals(line.substring(0, 22), DisclosureGroupRecordCodec.formatAscii(e).substring(0, 22));
        }

        List<String> tcatLines = Files.readAllLines(asciiDir.resolve("tcatbal.txt"));
        assertEquals(50, tcatLines.size());
        for (String line : tcatLines) {
            TransactionCategoryBalanceEntity e = TransactionCategoryBalanceRecordCodec.parseAscii(line);
            assertEquals(line.substring(0, 28), TransactionCategoryBalanceRecordCodec.formatAscii(e).substring(0, 28));
        }

        List<String> catgLines = Files.readAllLines(asciiDir.resolve("trancatg.txt"));
        assertEquals(18, catgLines.size());
        for (String line : catgLines) {
            TransactionCategoryEntity e = TransactionCategoryRecordCodec.parseAscii(line);
            assertEquals(line.substring(0, 56), TransactionCategoryRecordCodec.formatAscii(e).substring(0, 56));
        }

        List<String> typeLines = Files.readAllLines(asciiDir.resolve("trantype.txt"));
        assertEquals(7, typeLines.size());
        for (String line : typeLines) {
            TransactionTypeEntity e = TransactionTypeRecordCodec.parseAscii(line);
            assertEquals(line.substring(0, 52), TransactionTypeRecordCodec.formatAscii(e).substring(0, 52));
        }
    }

    @Test
    void parseEbcdicSampleFilesAndDalytranInitPlaceholder() throws IOException {
        Path ebcdicDir = repoRoot().resolve("app/data/EBCDIC");

        // USRSEC.PS (10 records of 80 bytes)
        byte[] usrBytes = Files.readAllBytes(ebcdicDir.resolve("AWS.M2.CARDDEMO.USRSEC.PS"));
        assertEquals(800, usrBytes.length);
        UserSecurityEntity admin = UserSecurityRecordCodec.parseEbcdic(usrBytes, 0);
        assertEquals("ADMIN001", admin.getUserId());
        assertEquals("MARGARET", admin.getFirstName());
        assertEquals("GOLD", admin.getLastName());
        assertEquals("PASSWORD", admin.getPassword());
        assertEquals("A", admin.getUserType());
        assertArrayEquals(
                java.util.Arrays.copyOfRange(usrBytes, 0, UserSecurityRecordCodec.RECORD_LENGTH),
                UserSecurityRecordCodec.formatEbcdic(admin));

        // ACCTDATA.PS matches ASCII acctdata.txt
        byte[] acctBytes = Files.readAllBytes(ebcdicDir.resolve("AWS.M2.CARDDEMO.ACCTDATA.PS"));
        List<String> acctLines = Files.readAllLines(repoRoot().resolve("app/data/ASCII/acctdata.txt"));
        assertEquals(50 * AccountRecordCodec.RECORD_LENGTH, acctBytes.length);
        for (int i = 0; i < 50; i++) {
            AccountEntity fromEbcdic = AccountRecordCodec.parseEbcdic(acctBytes, i * AccountRecordCodec.RECORD_LENGTH);
            AccountEntity fromAscii = AccountRecordCodec.parseAscii(acctLines.get(i));
            assertEquals(fromAscii.getAcctId(), fromEbcdic.getAcctId());
            assertEquals(fromAscii.getCurrBal(), fromEbcdic.getCurrBal());
            assertEquals(fromAscii.getCreditLimit(), fromEbcdic.getCreditLimit());
        }

        // DALYTRAN.PS.INIT is a LOW-VALUES placeholder, not a transaction
        byte[] initBytes = Files.readAllBytes(ebcdicDir.resolve("AWS.M2.CARDDEMO.DALYTRAN.PS.INIT"));
        assertEquals(TransactionRecordCodec.RECORD_LENGTH, initBytes.length);
        assertTrue(TransactionRecordCodec.isLowValuesPlaceholder(initBytes, 0));
        assertTrue(TransactionRecordCodec.parseEbcdicOrEmpty(initBytes, 0).isEmpty());

        // DALYTRAN.PS has 300 real transactions
        byte[] dalyBytes = Files.readAllBytes(ebcdicDir.resolve("AWS.M2.CARDDEMO.DALYTRAN.PS"));
        assertEquals(300 * TransactionRecordCodec.RECORD_LENGTH, dalyBytes.length);
        assertFalse(TransactionRecordCodec.isLowValuesPlaceholder(dalyBytes, 0));
        TransactionEntity firstTran = TransactionRecordCodec.parseEbcdic(dalyBytes, 0);
        assertEquals("0000000000683580", firstTran.getTranId());
        assertEquals("01", firstTran.getTranTypeCd());
    }

    @Test
    void parseAndRoundTripExportDataPs() throws IOException {
        byte[] exportBytes = Files.readAllBytes(
                repoRoot().resolve("app/data/EBCDIC/AWS.M2.CARDDEMO.EXPORT.DATA.PS"));
        assertEquals(500 * ExportRecordCodec.RECORD_LENGTH, exportBytes.length);

        Map<String, Integer> counts = new HashMap<>();
        for (int i = 0; i < exportBytes.length; i += ExportRecordCodec.RECORD_LENGTH) {
            ExportRecordCodec.ExportRecord rec = ExportRecordCodec.parseEbcdic(exportBytes, i);
            counts.merge(rec.recType(), 1, Integer::sum);

            byte[] reencoded = ExportRecordCodec.formatEbcdic(rec);
            ExportRecordCodec.ExportRecord reparsed = ExportRecordCodec.parseEbcdic(reencoded, 0);
            assertEquals(rec.recType(), reparsed.recType());
            assertEquals(rec.sequenceNum(), reparsed.sequenceNum());
            assertEquals(rec.branchId(), reparsed.branchId());
            assertEquals(rec.regionCode(), reparsed.regionCode());
        }

        assertEquals(50, counts.get(ExportRecordCodec.TYPE_CUSTOMER));
        assertEquals(50, counts.get(ExportRecordCodec.TYPE_ACCOUNT));
        assertEquals(50, counts.get(ExportRecordCodec.TYPE_CARD_XREF));
        assertEquals(300, counts.get(ExportRecordCodec.TYPE_TRANSACTION));
        assertEquals(50, counts.get(ExportRecordCodec.TYPE_CARD));
    }

    @Test
    void parseAndRoundTripImsDbpautp0Unload() throws IOException {
        byte[] imsBytes = Files.readAllBytes(
                repoRoot().resolve("app/app-authorization-ims-db2-mq/data/EBCDIC/AWS.M2.CARDDEMO.IMSDATA.DBPAUTP0.dat"));

        ImsPendingAuthUnloadCodec.UnloadDataset dataset = ImsPendingAuthUnloadCodec.parseUnloadFile(imsBytes);
        assertEquals(21, dataset.summaries().size());
        assertEquals(202, dataset.details().size());

        PendingAuthSummaryEntity firstSummary = dataset.summaries().get(0);
        assertEquals(1L, firstSummary.getAcctId());
        assertEquals(1L, firstSummary.getCustId());
        byte[] summaryBytes = ImsPendingAuthUnloadCodec.formatSummarySegment(firstSummary);
        PendingAuthSummaryEntity reparsedSummary = ImsPendingAuthUnloadCodec.parseSummarySegment(summaryBytes, 0, summaryBytes.length);
        assertEquals(firstSummary.getAcctId(), reparsedSummary.getAcctId());
        assertEquals(firstSummary.getCreditLimit(), reparsedSummary.getCreditLimit());
        assertEquals(firstSummary.getApprovedAuthAmt(), reparsedSummary.getApprovedAuthAmt());

        PendingAuthDetailEntity firstDetail = dataset.details().get(0);
        assertEquals(1L, firstDetail.getAcctId());
        assertFalse(firstDetail.getCardNum().isEmpty());
        byte[] detailBytes = ImsPendingAuthUnloadCodec.formatDetailSegment(firstDetail);
        PendingAuthDetailEntity reparsedDetail = ImsPendingAuthUnloadCodec.parseDetailSegment(
                firstDetail.getAcctId(), detailBytes, 0, detailBytes.length);
        assertEquals(firstDetail.getAuthDate9c(), reparsedDetail.getAuthDate9c());
        assertEquals(firstDetail.getAuthTime9c(), reparsedDetail.getAuthTime9c());
        assertEquals(firstDetail.getTransactionAmt(), reparsedDetail.getTransactionAmt());
        assertEquals(firstDetail.getMerchantName(), reparsedDetail.getMerchantName());
    }

    @Test
    void transactionReportLinesAre133Bytes() {
        assertEquals(133, TransactionReportRecordCodec.formatNameHeader("2022-01-01", "2022-01-31").length());
        assertEquals(133, TransactionReportRecordCodec.formatColumnHeader1().length());
        assertEquals(133, TransactionReportRecordCodec.formatColumnHeader2().length());
        String detail = TransactionReportRecordCodec.formatDetailLine(
                "0000000000683580", "00000000001", "01", "Purchase", 1, "Regular Sales Draft", "POS TERM",
                new BigDecimal("19.40"));
        assertEquals(133, detail.length());
        assertTrue(detail.contains("19.40"));
        assertEquals(133, TransactionReportRecordCodec.formatPageTotal(new BigDecimal("19.40")).length());
        assertEquals(133, TransactionReportRecordCodec.formatAccountTotal(new BigDecimal("-5.00")).length());
        assertEquals(133, TransactionReportRecordCodec.formatGrandTotal(new BigDecimal("1234.56")).length());
    }
}
