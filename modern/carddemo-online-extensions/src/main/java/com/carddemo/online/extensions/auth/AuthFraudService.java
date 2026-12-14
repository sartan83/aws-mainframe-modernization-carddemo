package com.carddemo.online.extensions.auth;

import com.carddemo.common.CardDemoClock;
import com.carddemo.data.entity.AuthFraudReportEntity;
import com.carddemo.data.entity.AuthFraudReportId;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthDetailId;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.repository.AuthFraudReportRepository;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * Migration of COBOL {@code COPAUS2C.cbl}:
 * Inserts or updates DB2 {@code AUTHFRDS} ({@code auth_fraud_report}) when a user
 * marks or removes fraud (PF5) on {@code COPAU01}, and updates {@code pending_auth_detail}.
 */
@Service
public class AuthFraudService {

    public static final String FRAUD_CONFIRMED = "F";
    public static final String FRAUD_REMOVED = "R";

    private static final int NINES_COMPLEMENT_TIME = 999999999;
    private static final DateTimeFormatter MM_DD_YY = DateTimeFormatter.ofPattern("MM/dd/yy");

    private final PendingAuthDetailRepository detailRepository;
    private final PendingAuthSummaryRepository summaryRepository;
    private final AuthFraudReportRepository fraudReportRepository;
    private final CardDemoClock clock;

    public AuthFraudService(
            PendingAuthDetailRepository detailRepository,
            PendingAuthSummaryRepository summaryRepository,
            AuthFraudReportRepository fraudReportRepository,
            CardDemoClock clock) {
        this.detailRepository = detailRepository;
        this.summaryRepository = summaryRepository;
        this.fraudReportRepository = fraudReportRepository;
        this.clock = clock;
    }

    /**
     * Toggles fraud status on a pending authorization detail ({@code 'F'} <-> {@code 'R'})
     * and upserts the corresponding {@code auth_fraud_report} row (mirroring {@code COPAUS2C}
     * INSERT with SQLCODE -803 fallback to UPDATE).
     */
    @Transactional
    public FraudToggleResult toggleFraud(Long acctId, int authDate9c, int authTime9c) {
        Optional<PendingAuthDetailEntity> detailOpt =
                detailRepository.findById(new PendingAuthDetailId(acctId, authDate9c, authTime9c));
        if (detailOpt.isEmpty()) {
            return new FraudToggleResult(false, "", "", "Authorization Detail not found", null);
        }

        PendingAuthDetailEntity detail = detailOpt.get();
        String newFraudAction = FRAUD_CONFIRMED.equalsIgnoreCase(detail.getAuthFraud())
                ? FRAUD_REMOVED
                : FRAUD_CONFIRMED;

        LocalDate reportDate = clock.today();
        String reportDateStr = reportDate.format(MM_DD_YY);
        LocalDateTime authTs = reconstructAuthTimestamp(detail);

        Long custId = summaryRepository.findById(acctId)
                .map(PendingAuthSummaryEntity::getCustId)
                .orElse(0L);

        AuthFraudReportId reportId = new AuthFraudReportId(detail.getCardNum(), authTs);
        Optional<AuthFraudReportEntity> existingOpt = fraudReportRepository.findById(reportId);
        boolean isUpdate = existingOpt.isPresent();

        AuthFraudReportEntity report = existingOpt.orElseGet(AuthFraudReportEntity::new);
        report.setCardNum(detail.getCardNum());
        report.setAuthTs(authTs);
        report.setAuthType(detail.getAuthType());
        report.setCardExpiryDate(detail.getCardExpiryDate());
        report.setMessageType(detail.getMessageType());
        report.setMessageSource(detail.getMessageSource());
        report.setAuthIdCode(detail.getAuthIdCode());
        report.setAuthRespCode(detail.getAuthRespCode());
        report.setAuthRespReason(detail.getAuthRespReason());
        report.setProcessingCode(detail.getProcessingCode());
        report.setTransactionAmt(detail.getTransactionAmt());
        report.setApprovedAmt(detail.getApprovedAmt());
        report.setMerchantCategoryCode(detail.getMerchantCategoryCode());
        report.setAcquirerCountryCode(detail.getAcquirerCountryCode());
        report.setPosEntryMode(detail.getPosEntryMode() == null ? (short) 0 : detail.getPosEntryMode().shortValue());
        report.setMerchantId(detail.getMerchantId());
        report.setMerchantName(detail.getMerchantName());
        report.setMerchantCity(detail.getMerchantCity());
        report.setMerchantState(detail.getMerchantState());
        report.setMerchantZip(detail.getMerchantZip());
        report.setTransactionId(detail.getTransactionId());
        report.setMatchStatus(detail.getMatchStatus());
        report.setAuthFraud(newFraudAction);
        report.setFraudRptDate(reportDate);
        report.setAcctId(acctId);
        report.setCustId(custId);

        AuthFraudReportEntity savedReport = fraudReportRepository.save(report);

        detail.setAuthFraud(newFraudAction);
        detail.setFraudRptDate(reportDateStr);
        detailRepository.save(detail);

        String operation = isUpdate ? "UPDT SUCCESS" : "ADD SUCCESS";
        String message = FRAUD_CONFIRMED.equals(newFraudAction)
                ? "Authorization marked as Fraud (" + operation + ")"
                : "Fraud mark removed from Authorization (" + operation + ")";

        return new FraudToggleResult(true, newFraudAction, operation, message, savedReport);
    }

    public List<AuthFraudReportEntity> listFraudReports(Long acctId, String cardNum) {
        if (acctId != null) {
            return fraudReportRepository.findByAcctIdOrderByAuthTsDesc(acctId);
        }
        if (cardNum != null && !cardNum.isBlank()) {
            return fraudReportRepository.findByCardNumOrderByAuthTsDesc(cardNum.trim());
        }
        return fraudReportRepository.findAll();
    }

    public static LocalDateTime reconstructAuthTimestamp(PendingAuthDetailEntity detail) {
        LocalDate date = parseOrigDate(detail.getAuthOrigDate());
        LocalTime time = reconstructTime(detail.getAuthTime9c(), detail.getAuthOrigTime());
        return LocalDateTime.of(date, time);
    }

    private static LocalDate parseOrigDate(String yymmdd) {
        if (yymmdd != null && yymmdd.trim().length() == 6 && yymmdd.trim().chars().allMatch(Character::isDigit)) {
            String s = yymmdd.trim();
            int year = 2000 + Integer.parseInt(s.substring(0, 2));
            int month = Integer.parseInt(s.substring(2, 4));
            int day = Integer.parseInt(s.substring(4, 6));
            try {
                return LocalDate.of(year, month, day);
            } catch (RuntimeException ignored) {
                // fall back below
            }
        }
        return LocalDate.of(2000, 1, 1);
    }

    private static LocalTime reconstructTime(Integer authTime9c, String origTime) {
        if (authTime9c != null) {
            int hhmmssmmm = NINES_COMPLEMENT_TIME - authTime9c;
            if (hhmmssmmm >= 0) {
                int millis = hhmmssmmm % 1000;
                int hhmmss = hhmmssmmm / 1000;
                int sec = hhmmss % 100;
                int min = (hhmmss / 100) % 100;
                int hour = hhmmss / 10000;
                if (hour >= 0 && hour < 24 && min >= 0 && min < 60 && sec >= 0 && sec < 60) {
                    return LocalTime.of(hour, min, sec, millis * 1_000_000);
                }
            }
        }
        if (origTime != null && origTime.trim().length() == 6 && origTime.trim().chars().allMatch(Character::isDigit)) {
            String s = origTime.trim();
            try {
                return LocalTime.of(
                        Integer.parseInt(s.substring(0, 2)),
                        Integer.parseInt(s.substring(2, 4)),
                        Integer.parseInt(s.substring(4, 6)));
            } catch (RuntimeException ignored) {
                // fall back below
            }
        }
        return LocalTime.MIDNIGHT;
    }

    public record FraudToggleResult(
            boolean success,
            String fraudStatus,
            String operation,
            String message,
            AuthFraudReportEntity report) {
    }
}
