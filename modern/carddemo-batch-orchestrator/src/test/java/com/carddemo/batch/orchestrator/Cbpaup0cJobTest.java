package com.carddemo.batch.orchestrator;

import com.carddemo.batch.orchestrator.jobs.Cbpaup0cPurgeService;
import com.carddemo.batch.orchestrator.model.BatchStepResult;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthDetailId;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Cbpaup0cJobTest extends AbstractBatchOrchestratorIntegrationTest {

    @Autowired
    FullBatchCycleService fullBatchCycleService;

    @Autowired
    PendingAuthSummaryRepository summaryRepository;

    @Autowired
    PendingAuthDetailRepository detailRepository;

    @BeforeEach
    void cleanTables() {
        detailRepository.deleteAll();
        summaryRepository.deleteAll();
    }

    @Test
    void purgesExpiredDetailsUpdatesSurvivingSummaryAndDeletesEmptySummary() {
        // Business date: 2026-01-20 -> YYDDD = 26020; expiryDays = 5 -> authDate <= 26015 is expired
        int expiredYyddd = Cbpaup0cPurgeService.toYyddd(LocalDate.of(2026, 1, 10)); // 26010 (diff=10 >= 5)
        int freshYyddd = Cbpaup0cPurgeService.toYyddd(LocalDate.of(2026, 1, 18));   // 26018 (diff=2 < 5)

        // Account 1001: 1 expired approved ($100), 1 expired declined ($50), 1 fresh approved ($75) -> survives with 1 approved ($75)
        PendingAuthSummaryEntity s1 = summary(1001L, 10L, 2, 1, "175.00", "50.00");
        summaryRepository.save(s1);
        detailRepository.save(detail(1001L, 99999 - expiredYyddd, 100001, "00", "100.00", "100.00"));
        detailRepository.save(detail(1001L, 99999 - expiredYyddd, 100002, "05", "50.00", "0.00"));
        detailRepository.save(detail(1001L, 99999 - freshYyddd, 100003, "00", "75.00", "75.00"));

        // Account 1002: 1 expired approved ($200) -> summary counts drop to 0/0 and summary is deleted
        PendingAuthSummaryEntity s2 = summary(1002L, 11L, 1, 0, "200.00", "0.00");
        summaryRepository.save(s2);
        detailRepository.save(detail(1002L, 99999 - expiredYyddd, 200001, "00", "200.00", "200.00"));

        BatchStepResult result = fullBatchCycleService.runSingleJob("cbpaup0cJob", Map.of(
                "currentDate", "2026-01-20",
                "expiryDays", "5"
        ));

        assertEquals(FullBatchCycleService.STATUS_COMPLETED, result.status());
        assertEquals(2, result.metrics().get("summariesRead"));
        assertEquals(1, result.metrics().get("summariesDeleted"));
        assertEquals(4, result.metrics().get("detailsRead"));
        assertEquals(3, result.metrics().get("detailsDeleted"));

        // Account 1001 survives with decremented counters and amounts
        PendingAuthSummaryEntity updatedS1 = summaryRepository.findById(1001L).orElseThrow();
        assertEquals(1, updatedS1.getApprovedAuthCnt());
        assertEquals(0, updatedS1.getDeclinedAuthCnt());
        assertEquals(0, new BigDecimal("75.00").compareTo(updatedS1.getApprovedAuthAmt()));
        assertEquals(0, BigDecimal.ZERO.compareTo(updatedS1.getDeclinedAuthAmt()));
        assertTrue(detailRepository.existsById(new PendingAuthDetailId(1001L, 99999 - freshYyddd, 100003)));
        assertFalse(detailRepository.existsById(new PendingAuthDetailId(1001L, 99999 - expiredYyddd, 100001)));

        // Account 1002 deleted
        assertFalse(summaryRepository.existsById(1002L));
        assertEquals(1, detailRepository.count());
    }

    @Test
    void parsesCobolParmInfoZeroExpiryDays() {
        int todayYyddd = Cbpaup0cPurgeService.toYyddd(LocalDate.of(2026, 1, 20));
        summaryRepository.save(summary(2001L, 20L, 1, 0, "40.00", "0.00"));
        detailRepository.save(detail(2001L, 99999 - todayYyddd, 300001, "00", "40.00", "40.00"));

        // CBPAUP0J.jcl SYSIN format: "00,00001,00001,Y"
        BatchStepResult result = fullBatchCycleService.runSingleJob("cbpaup0cJob", Map.of(
                "currentDate", "26020",
                "parmInfo", "00,00001,00001,Y"
        ));

        assertEquals(FullBatchCycleService.STATUS_COMPLETED, result.status());
        assertEquals(0, result.metrics().get("expiryDays"));
        assertEquals(1, result.metrics().get("summariesDeleted"));
        assertEquals(1, result.metrics().get("detailsDeleted"));
        assertEquals(0, summaryRepository.count());
    }

    private static PendingAuthSummaryEntity summary(
            long acctId, long custId, int approvedCnt, int declinedCnt, String approvedAmt, String declinedAmt) {
        PendingAuthSummaryEntity e = new PendingAuthSummaryEntity();
        e.setAcctId(acctId);
        e.setCustId(custId);
        e.setApprovedAuthCnt(approvedCnt);
        e.setDeclinedAuthCnt(declinedCnt);
        e.setApprovedAuthAmt(new BigDecimal(approvedAmt));
        e.setDeclinedAuthAmt(new BigDecimal(declinedAmt));
        return e;
    }

    private static PendingAuthDetailEntity detail(
            long acctId, int authDate9c, int authTime9c, String respCode, String txAmt, String approvedAmt) {
        PendingAuthDetailEntity d = new PendingAuthDetailEntity();
        d.setAcctId(acctId);
        d.setAuthDate9c(authDate9c);
        d.setAuthTime9c(authTime9c);
        d.setAuthRespCode(respCode);
        d.setTransactionAmt(new BigDecimal(txAmt));
        d.setApprovedAmt(new BigDecimal(approvedAmt));
        d.setCardNum("4000000000000001");
        return d;
    }
}
