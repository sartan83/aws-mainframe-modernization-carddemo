package com.carddemo.batch.orchestrator.jobs;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * Port of {@code CBPAUP0C.cbl} (Delete Expired Pending Authorization Messages).
 *
 * <p>Evaluates every {@code PAUTDTL1} child row against {@code CURRENT-YYDDD - (99999 - PA-AUTH-DATE-9C) >= WS-EXPIRY-DAYS},
 * decrements the parent {@code PAUTSUM0} approved/declined counters and amounts accordingly, deletes expired
 * detail rows, and deletes the parent summary row once both counters reach {@code <= 0}.
 */
@Service
public class Cbpaup0cPurgeService {

    private static final Logger log = LoggerFactory.getLogger(Cbpaup0cPurgeService.class);

    public static final int DEFAULT_EXPIRY_DAYS = 5;
    public static final String APPROVED_RESP_CODE = "00";

    public record PurgeSummary(
            int currentYyddd,
            int expiryDays,
            int summariesRead,
            int summariesDeleted,
            int detailsRead,
            int detailsDeleted
    ) {
    }

    private final PendingAuthSummaryRepository summaryRepository;
    private final PendingAuthDetailRepository detailRepository;
    private final CardDemoClock clock;

    public Cbpaup0cPurgeService(
            PendingAuthSummaryRepository summaryRepository,
            PendingAuthDetailRepository detailRepository,
            CardDemoClock clock) {
        this.summaryRepository = summaryRepository;
        this.detailRepository = detailRepository;
        this.clock = clock;
    }

    @Transactional
    public PurgeSummary purgeExpiredAuthorizations(Integer expiryDaysParam, String currentDateParam, String parmInfo) {
        int expiryDays = resolveExpiryDays(expiryDaysParam, parmInfo);
        int currentYyddd = resolveCurrentYyddd(currentDateParam);

        int summariesRead = 0;
        int summariesDeleted = 0;
        int detailsRead = 0;
        int detailsDeleted = 0;

        List<PendingAuthSummaryEntity> summaries = summaryRepository.findAll(Sort.by(Sort.Direction.ASC, "acctId"));
        for (PendingAuthSummaryEntity summary : summaries) {
            summariesRead++;
            List<PendingAuthDetailEntity> details =
                    detailRepository.findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(summary.getAcctId());
            boolean summaryModified = false;

            for (PendingAuthDetailEntity detail : details) {
                detailsRead++;
                int authDateYyddd = 99999 - detail.getAuthDate9c();
                int dayDiff = currentYyddd - authDateYyddd;
                if (dayDiff >= expiryDays) {
                    if (APPROVED_RESP_CODE.equals(detail.getAuthRespCode())) {
                        summary.setApprovedAuthCnt(summary.getApprovedAuthCnt() - 1);
                        summary.setApprovedAuthAmt(summary.getApprovedAuthAmt().subtract(detail.getApprovedAmt()));
                    } else {
                        summary.setDeclinedAuthCnt(summary.getDeclinedAuthCnt() - 1);
                        summary.setDeclinedAuthAmt(summary.getDeclinedAuthAmt().subtract(detail.getTransactionAmt()));
                    }
                    detailRepository.delete(detail);
                    detailsDeleted++;
                    summaryModified = true;
                }
            }

            if (summaryModified) {
                detailRepository.flush();
            }

            if (summary.getApprovedAuthCnt() <= 0 && summary.getDeclinedAuthCnt() <= 0) {
                summaryRepository.delete(summary);
                summariesDeleted++;
            } else if (summaryModified) {
                summaryRepository.save(summary);
            }
        }
        summaryRepository.flush();

        log.info("CBPAUP0C completed: currentYyddd={} expiryDays={} summariesRead={} summariesDeleted={} detailsRead={} detailsDeleted={}",
                currentYyddd, expiryDays, summariesRead, summariesDeleted, detailsRead, detailsDeleted);

        return new PurgeSummary(currentYyddd, expiryDays, summariesRead, summariesDeleted, detailsRead, detailsDeleted);
    }

    public static int toYyddd(LocalDate date) {
        return (date.getYear() % 100) * 1000 + date.getDayOfYear();
    }

    private int resolveExpiryDays(Integer expiryDaysParam, String parmInfo) {
        if (expiryDaysParam != null) {
            return expiryDaysParam;
        }
        if (parmInfo != null && parmInfo.length() >= 2) {
            String prefix = parmInfo.substring(0, 2).trim();
            if (prefix.matches("\\d+")) {
                return Integer.parseInt(prefix);
            }
        }
        return DEFAULT_EXPIRY_DAYS;
    }

    private int resolveCurrentYyddd(String currentDateParam) {
        if (currentDateParam == null || currentDateParam.isBlank()) {
            return toYyddd(clock.today());
        }
        String trimmed = currentDateParam.trim();
        if (trimmed.matches("\\d{5}")) {
            return Integer.parseInt(trimmed);
        }
        return toYyddd(LocalDate.parse(trimmed));
    }
}
