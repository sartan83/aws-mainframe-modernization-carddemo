package com.carddemo.batch.posting;

import com.carddemo.batch.posting.io.FixedWidthRecordIo;
import com.carddemo.batch.posting.model.CombTranResult;
import com.carddemo.batch.posting.model.TranBkpResult;
import com.carddemo.batch.posting.model.TranReptResult;
import com.carddemo.batch.posting.service.CombineTransactionsService;
import com.carddemo.batch.posting.service.TransactionBackupService;
import com.carddemo.batch.posting.service.TransactionReportService;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.TransactionCategoryRecordCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.codec.TransactionTypeRecordCodec;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.entity.TransactionTypeEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TranBkpCombTranAndReportUnitTest {

    @TempDir
    Path tempDir;

    @Test
    void tranbkpAndCombtranFileModeSortByTranIdAndSkipLowValues() throws Exception {
        Path source = tempDir.resolve("source_tran.txt");
        FixedWidthRecordIo.writeLineSequential(source, List.of(
                TransactionRecordCodec.formatAscii(makeTran("0000000000000020", "10.00", "1000000000000001", "2022-07-01-12.00.00.000000")),
                TransactionRecordCodec.formatAscii(makeTran("0000000000000010", "20.00", "1000000000000001", "2022-07-01-12.00.00.000000"))
        ), TransactionRecordCodec.RECORD_LENGTH);

        Path backup = tempDir.resolve("backup.txt");
        TranBkpResult bkp = TransactionBackupService.backupTransactionsFileMode(source, backup);
        assertEquals(2, bkp.backedUpCount());
        assertEquals(0, bkp.deletedCount());

        Path sysTran = tempDir.resolve("systran.txt");
        FixedWidthRecordIo.writeLineSequential(sysTran, List.of(
                "\u0000".repeat(350),
                TransactionRecordCodec.formatAscii(makeTran("0000000000000015", "5.00", "1000000000000001", "2022-07-02-12.00.00.000000"))
        ), TransactionRecordCodec.RECORD_LENGTH);

        Path combined = tempDir.resolve("combined.txt");
        CombTranResult comb = CombineTransactionsService.combineTransactionsFileMode(backup, sysTran, combined);
        assertEquals(2, comb.backupInputCount());
        assertEquals(1, comb.dailyInputCount());
        assertEquals(3, comb.combinedCount());

        List<String> lines = FixedWidthRecordIo.readRecords(combined, TransactionRecordCodec.RECORD_LENGTH);
        assertEquals("0000000000000010", TransactionRecordCodec.parseAscii(lines.get(0)).getTranId());
        assertEquals("0000000000000015", TransactionRecordCodec.parseAscii(lines.get(1)).getTranId());
        assertEquals("0000000000000020", TransactionRecordCodec.parseAscii(lines.get(2)).getTranId());
    }

    @Test
    void tranreptFiltersByDateRangeAndHandlesEmptyDateParm() throws Exception {
        Path xrefFile = tempDir.resolve("xref.txt");
        FixedWidthRecordIo.writeLineSequential(xrefFile, List.of(
                CardXrefRecordCodec.formatAscii(new CardXrefEntity("1000000000000001", 1L, 1L))
        ), CardXrefRecordCodec.RECORD_LENGTH);

        Path ttypeFile = tempDir.resolve("trantype.txt");
        FixedWidthRecordIo.writeLineSequential(ttypeFile, List.of(
                TransactionTypeRecordCodec.formatAscii(new TransactionTypeEntity("01", "Purchase"))
        ), TransactionTypeRecordCodec.RECORD_LENGTH);

        Path tcatFile = tempDir.resolve("trancatg.txt");
        FixedWidthRecordIo.writeLineSequential(tcatFile, List.of(
                TransactionCategoryRecordCodec.formatAscii(new TransactionCategoryEntity("01", 1, "Regular Sales Draft"))
        ), TransactionCategoryRecordCodec.RECORD_LENGTH);

        Path tranFile = tempDir.resolve("tran.txt");
        FixedWidthRecordIo.writeLineSequential(tranFile, List.of(
                TransactionRecordCodec.formatAscii(makeTran("0000000000000001", "10.00", "1000000000000001", "2021-12-31-12.00.00.000000")),
                TransactionRecordCodec.formatAscii(makeTran("0000000000000002", "25.50", "1000000000000001", "2022-06-15-12.00.00.000000"))
        ), TransactionRecordCodec.RECORD_LENGTH);

        Path dateParm = tempDir.resolve("dateparm.txt");
        Files.writeString(dateParm, "2022-01-01 2022-12-31\n");

        Path reptOut = tempDir.resolve("rept.seq");
        TranReptResult res = TransactionReportService.generateReportFileMode(
                tranFile, xrefFile, ttypeFile, tcatFile, dateParm, reptOut, true);
        assertEquals(1, res.transactionCount());
        assertEquals(8, res.lineCount()); // 4 header + 1 detail + 1 page total + 1 dash + 1 grand total
        assertTrue(res.reportLines().getFirst().contains("Date Range: 2022-01-01 to 2022-12-31"));

        // Empty dateparm produces empty report
        Path emptyParm = tempDir.resolve("empty_parm.txt");
        Files.writeString(emptyParm, "");
        Path emptyRept = tempDir.resolve("empty_rept.seq");
        TranReptResult emptyRes = TransactionReportService.generateReportFileMode(
                tranFile, xrefFile, ttypeFile, tcatFile, emptyParm, emptyRept, true);
        assertEquals(0, emptyRes.transactionCount());
        assertEquals(0, emptyRes.lineCount());
        assertEquals(0L, Files.size(emptyRept));
    }

    private static TransactionEntity makeTran(String id, String amt, String cardNum, String procTs) {
        TransactionEntity t = new TransactionEntity();
        t.setTranId(id);
        t.setTranTypeCd("01");
        t.setTranCatCd(1);
        t.setTranSource("POS TERM");
        t.setTranDesc("Sample");
        t.setTranAmt(new BigDecimal(amt));
        t.setTranMerchantId(800000000L);
        t.setTranMerchantName("Merchant");
        t.setTranMerchantCity("City");
        t.setTranMerchantZip("10001");
        t.setTranCardNum(cardNum);
        t.setTranOrigTs(procTs);
        t.setTranProcTs(procTs);
        return t;
    }
}
