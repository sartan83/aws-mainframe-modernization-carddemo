package com.carddemo.batch.posting.service;

import com.carddemo.batch.posting.io.FixedWidthRecordIo;
import com.carddemo.batch.posting.model.TranReptResult;
import com.carddemo.data.codec.CardXrefRecordCodec;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.codec.TransactionCategoryRecordCodec;
import com.carddemo.data.codec.TransactionRecordCodec;
import com.carddemo.data.codec.TransactionReportRecordCodec;
import com.carddemo.data.codec.TransactionTypeRecordCodec;
import com.carddemo.data.entity.CardXrefEntity;
import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionCategoryId;
import com.carddemo.data.entity.TransactionEntity;
import com.carddemo.data.entity.TransactionTypeEntity;
import com.carddemo.data.repository.CardXrefRepository;
import com.carddemo.data.repository.TransactionCategoryRepository;
import com.carddemo.data.repository.TransactionRepository;
import com.carddemo.data.repository.TransactionTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Migration of {@code CBTRN03C.cbl} ({@code TRANREPT.jcl} / {@code TRANREPT.prc}):
 * generates the 133-byte fixed-width Daily Transaction Report for a date range
 * with page headers, account subtotals, page subtotals, and grand total.
 */
@Service
public class TransactionReportService {

    public static final int PAGE_SIZE = 20;
    public static final int DATEPARM_RECORD_LENGTH = 80;
    private static final String BLANK_LINE = " ".repeat(TransactionReportRecordCodec.LINE_LENGTH);
    private static final DecimalFormatSymbols US_SYMBOLS = DecimalFormatSymbols.getInstance(Locale.US);

    private final TransactionRepository transactionRepository;
    private final CardXrefRepository cardXrefRepository;
    private final TransactionTypeRepository transactionTypeRepository;
    private final TransactionCategoryRepository transactionCategoryRepository;

    public TransactionReportService(
            TransactionRepository transactionRepository,
            CardXrefRepository cardXrefRepository,
            TransactionTypeRepository transactionTypeRepository,
            TransactionCategoryRepository transactionCategoryRepository) {
        this.transactionRepository = Objects.requireNonNull(transactionRepository, "transactionRepository must not be null");
        this.cardXrefRepository = Objects.requireNonNull(cardXrefRepository, "cardXrefRepository must not be null");
        this.transactionTypeRepository = Objects.requireNonNull(transactionTypeRepository, "transactionTypeRepository must not be null");
        this.transactionCategoryRepository = Objects.requireNonNull(transactionCategoryRepository, "transactionCategoryRepository must not be null");
    }

    /**
     * Generates the formatted transaction detail report from PostgreSQL for {@code [startDate, endDate]}
     * (inclusive on {@code tran_proc_ts(1:10)}), sorted by {@code tran_card_num} ascending as in
     * {@code TRANREPT.jcl} {@code STEP05R}.
     */
    @Transactional(readOnly = true)
    public TranReptResult generateReport(String startDate, String endDate, Path reportOutputFile) throws IOException {
        Objects.requireNonNull(startDate, "startDate must not be null");
        Objects.requireNonNull(endDate, "endDate must not be null");

        List<TransactionEntity> filtered = transactionRepository.findAll().stream()
                .filter(t -> isInDateRange(t.getTranProcTs(), startDate, endDate))
                .sorted(Comparator.comparing(
                        t -> EbcdicCodec.padRight(t.getTranCardNum(), 16)))
                .toList();

        TranReptResult result = renderReport(filtered, startDate, endDate, new JpaReportLookup());
        if (reportOutputFile != null) {
            FixedWidthRecordIo.writeFixedSequential(
                    reportOutputFile, result.reportLines(), TransactionReportRecordCodec.LINE_LENGTH);
        }
        return result;
    }

    /**
     * File-mode execution of {@code CBTRN03C} for direct GnuCOBOL golden-master parity against {@code tools/golden/}.
     * When {@code sortByCardNum} is {@code true}, performs the {@code TRANREPT.jcl} {@code STEP05R}
     * date-filter + card-number sort before running {@code CBTRN03C}; when {@code false}, reads
     * {@code tranFile} in its exact input order.
     */
    public static TranReptResult generateReportFileMode(
            Path tranFile,
            Path xrefFile,
            Path tranTypeFile,
            Path tranCatgFile,
            Path dateParmFile,
            Path reportOutputFile,
            boolean sortByCardNum) throws IOException {
        Objects.requireNonNull(tranFile, "tranFile must not be null");
        Objects.requireNonNull(xrefFile, "xrefFile must not be null");
        Objects.requireNonNull(tranTypeFile, "tranTypeFile must not be null");
        Objects.requireNonNull(tranCatgFile, "tranCatgFile must not be null");
        Objects.requireNonNull(dateParmFile, "dateParmFile must not be null");

        List<String> parmLines = FixedWidthRecordIo.readRecords(dateParmFile, DATEPARM_RECORD_LENGTH);
        if (parmLines.isEmpty()) {
            TranReptResult empty = new TranReptResult("", "", 0, 0, BigDecimal.ZERO.setScale(2), List.of());
            if (reportOutputFile != null) {
                FixedWidthRecordIo.writeFixedSequential(
                        reportOutputFile, List.of(), TransactionReportRecordCodec.LINE_LENGTH);
            }
            return empty;
        }
        String parm = parmLines.getFirst();
        String startDate = EbcdicCodec.slice(parm, 0, 10);
        String endDate = EbcdicCodec.slice(parm, 11, 10);

        List<TransactionEntity> transactions = new ArrayList<>();
        for (String line : FixedWidthRecordIo.readRecords(tranFile, TransactionRecordCodec.RECORD_LENGTH)) {
            TransactionRecordCodec.parseAsciiOrEmpty(line).ifPresent(transactions::add);
        }

        if (sortByCardNum) {
            transactions = transactions.stream()
                    .filter(t -> isInDateRange(t.getTranProcTs(), startDate, endDate))
                    .sorted(Comparator.comparing(t -> EbcdicCodec.padRight(t.getTranCardNum(), 16)))
                    .toList();
        }

        InMemoryReportLookup lookup = InMemoryReportLookup.loadFromFiles(xrefFile, tranTypeFile, tranCatgFile);
        TranReptResult result = renderReport(transactions, startDate, endDate, lookup);

        if (reportOutputFile != null) {
            FixedWidthRecordIo.writeFixedSequential(
                    reportOutputFile, result.reportLines(), TransactionReportRecordCodec.LINE_LENGTH);
        }
        return result;
    }

    /**
     * Exact port of {@code CBTRN03C.cbl} main loop and paragraphs {@code 1100-WRITE-TRANSACTION-REPORT}
     * through {@code 1120-WRITE-DETAIL}.
     */
    private static TranReptResult renderReport(
            List<TransactionEntity> transactions,
            String startDate,
            String endDate,
            ReportLookup lookup) {
        List<String> lines = new ArrayList<>();
        boolean firstTime = true;
        int lineCounter = 0;
        BigDecimal pageTotal = BigDecimal.ZERO.setScale(2);
        BigDecimal accountTotal = BigDecimal.ZERO.setScale(2);
        BigDecimal grandTotal = BigDecimal.ZERO.setScale(2);
        String currCardNum = "";
        Long currAcctId = null;
        int reportedTransactions = 0;
        TransactionEntity lastRead = null;

        for (TransactionEntity tran : transactions) {
            lastRead = tran;
            if (!isInDateRange(tran.getTranProcTs(), startDate, endDate)) {
                continue;
            }

            reportedTransactions++;
            String cardNum = tran.getTranCardNum() == null ? "" : tran.getTranCardNum();
            if (!currCardNum.equals(cardNum)) {
                if (!firstTime) {
                    lines.add(formatAccountTotalCobol(accountTotal));
                    accountTotal = BigDecimal.ZERO.setScale(2);
                    lineCounter++;
                    lines.add(TransactionReportRecordCodec.formatColumnHeader2());
                    lineCounter++;
                }
                currCardNum = cardNum;
                CardXrefEntity xref = lookup.findXref(cardNum)
                        .orElseThrow(() -> new IllegalStateException("INVALID CARD NUMBER : " + cardNum));
                currAcctId = xref.getAcctId();
            }

            TransactionTypeEntity tranType = lookup.findTranType(tran.getTranTypeCd())
                    .orElseThrow(() -> new IllegalStateException(
                            "INVALID TRANSACTION TYPE : " + tran.getTranTypeCd()));
            TransactionCategoryId catKey = new TransactionCategoryId(tran.getTranTypeCd(), tran.getTranCatCd());
            TransactionCategoryEntity tranCat = lookup.findTranCatg(catKey)
                    .orElseThrow(() -> new IllegalStateException(
                            "INVALID TRAN CATG KEY : " + tran.getTranTypeCd() + "/" + tran.getTranCatCd()));

            // 1100-WRITE-TRANSACTION-REPORT
            if (firstTime) {
                firstTime = false;
                lineCounter = appendHeaders(lines, startDate, endDate, lineCounter);
            }

            if (lineCounter % PAGE_SIZE == 0) {
                lines.add(formatPageTotalCobol(pageTotal));
                grandTotal = grandTotal.add(pageTotal);
                pageTotal = BigDecimal.ZERO.setScale(2);
                lineCounter++;
                lines.add(TransactionReportRecordCodec.formatColumnHeader2());
                lineCounter++;
                lineCounter = appendHeaders(lines, startDate, endDate, lineCounter);
            }

            BigDecimal amt = tran.getTranAmt() == null ? BigDecimal.ZERO : tran.getTranAmt();
            pageTotal = pageTotal.add(amt);
            accountTotal = accountTotal.add(amt);

            lines.add(formatDetailLineCobol(
                    tran.getTranId(),
                    EbcdicCodec.padLeftZero(currAcctId, 11),
                    tran.getTranTypeCd(),
                    tranType.getTranTypeDesc(),
                    tran.getTranCatCd(),
                    tranCat.getTranCatTypeDesc(),
                    tran.getTranSource(),
                    amt));
            lineCounter++;
        }

        // EOF handling matching CBTRN03C.cbl lines 173-204:
        // On EOF, TRAN-RECORD retains the last record read; if its date is in range,
        // COBOL adds TRAN-AMT to WS-PAGE-TOTAL & WS-ACCOUNT-TOTAL and writes Page + Grand Totals.
        if (lastRead != null && isInDateRange(lastRead.getTranProcTs(), startDate, endDate)) {
            BigDecimal lastAmt = lastRead.getTranAmt() == null ? BigDecimal.ZERO : lastRead.getTranAmt();
            pageTotal = pageTotal.add(lastAmt);
            accountTotal = accountTotal.add(lastAmt);

            lines.add(formatPageTotalCobol(pageTotal));
            grandTotal = grandTotal.add(pageTotal);
            lines.add(TransactionReportRecordCodec.formatColumnHeader2());
            lines.add(formatGrandTotalCobol(grandTotal));
        }

        return new TranReptResult(startDate, endDate, reportedTransactions, lines.size(), grandTotal, lines);
    }

    private static String formatDetailLineCobol(
            String tranId,
            String accountId,
            String tranTypeCd,
            String tranTypeDesc,
            int tranCatCd,
            String tranCatDesc,
            String tranSource,
            BigDecimal amount) {
        String raw = EbcdicCodec.padRight(tranId, 16)
                + " "
                + EbcdicCodec.padRight(accountId, 11)
                + " "
                + EbcdicCodec.padRight(tranTypeCd, 2)
                + "-"
                + EbcdicCodec.padRight(tranTypeDesc, 15)
                + " "
                + EbcdicCodec.padLeftZero(tranCatCd, 4)
                + "-"
                + EbcdicCodec.padRight(tranCatDesc, 29)
                + " "
                + EbcdicCodec.padRight(tranSource, 10)
                + "    "
                + formatCobolEditedAmount(amount, false)
                + "  ";
        return EbcdicCodec.padRight(raw, TransactionReportRecordCodec.LINE_LENGTH);
    }

    private static String formatPageTotalCobol(BigDecimal total) {
        String raw = EbcdicCodec.padRight("Page Total", 11)
                + ".".repeat(86)
                + formatCobolEditedAmount(total, true);
        return EbcdicCodec.padRight(raw, TransactionReportRecordCodec.LINE_LENGTH);
    }

    private static String formatAccountTotalCobol(BigDecimal total) {
        String raw = EbcdicCodec.padRight("Account Total", 13)
                + ".".repeat(84)
                + formatCobolEditedAmount(total, true);
        return EbcdicCodec.padRight(raw, TransactionReportRecordCodec.LINE_LENGTH);
    }

    private static String formatGrandTotalCobol(BigDecimal total) {
        String raw = EbcdicCodec.padRight("Grand Total", 11)
                + ".".repeat(86)
                + formatCobolEditedAmount(total, true);
        return EbcdicCodec.padRight(raw, TransactionReportRecordCodec.LINE_LENGTH);
    }

    /**
     * Exact COBOL numeric-edited formatting for {@code PIC -ZZZ,ZZZ,ZZZ.ZZ} ({@code alwaysShowSign=false})
     * and {@code PIC +ZZZ,ZZZ,ZZZ.ZZ} ({@code alwaysShowSign=true}):
     * suppresses leading zero before the decimal point (e.g. {@code 0.99} -> {@code .99})
     * and blanks out zero values ({@code 0.00} -> 15 spaces).
     */
    private static String formatCobolEditedAmount(BigDecimal amount, boolean alwaysShowSign) {
        BigDecimal scaled = (amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.HALF_UP);
        if (scaled.signum() == 0) {
            return " ".repeat(15);
        }
        String sign;
        if (scaled.signum() < 0) {
            sign = "-";
        } else {
            sign = alwaysShowSign ? "+" : " ";
        }
        BigDecimal abs = scaled.abs();
        String formatted;
        if (abs.compareTo(BigDecimal.ONE) < 0) {
            String plain = abs.toPlainString(); // "0.XX"
            formatted = plain.substring(1);     // ".XX"
        } else {
            DecimalFormat df = new DecimalFormat("###,###,##0.00", US_SYMBOLS);
            formatted = df.format(abs);
        }
        if (formatted.length() >= 14) {
            return sign + formatted.substring(formatted.length() - 14);
        }
        return sign + " ".repeat(14 - formatted.length()) + formatted;
    }

    private static int appendHeaders(List<String> lines, String startDate, String endDate, int lineCounter) {
        lines.add(TransactionReportRecordCodec.formatNameHeader(startDate, endDate));
        lines.add(BLANK_LINE);
        lines.add(TransactionReportRecordCodec.formatColumnHeader1());
        lines.add(TransactionReportRecordCodec.formatColumnHeader2());
        return lineCounter + 4;
    }

    private static boolean isInDateRange(String tranProcTs, String startDate, String endDate) {
        String datePart = tranProcTs == null ? "" : (tranProcTs.length() >= 10 ? tranProcTs.substring(0, 10) : tranProcTs);
        return datePart.compareTo(startDate) >= 0 && datePart.compareTo(endDate) <= 0;
    }

    private interface ReportLookup {
        Optional<CardXrefEntity> findXref(String cardNum);

        Optional<TransactionTypeEntity> findTranType(String tranType);

        Optional<TransactionCategoryEntity> findTranCatg(TransactionCategoryId id);
    }

    private final class JpaReportLookup implements ReportLookup {
        @Override
        public Optional<CardXrefEntity> findXref(String cardNum) {
            return cardXrefRepository.findById(cardNum);
        }

        @Override
        public Optional<TransactionTypeEntity> findTranType(String tranType) {
            return transactionTypeRepository.findById(tranType);
        }

        @Override
        public Optional<TransactionCategoryEntity> findTranCatg(TransactionCategoryId id) {
            return transactionCategoryRepository.findById(id);
        }
    }

    private static final class InMemoryReportLookup implements ReportLookup {
        private final Map<String, CardXrefEntity> xrefs = new HashMap<>();
        private final Map<String, TransactionTypeEntity> tranTypes = new HashMap<>();
        private final Map<TransactionCategoryId, TransactionCategoryEntity> tranCatgs = new HashMap<>();

        static InMemoryReportLookup loadFromFiles(
                Path xrefFile, Path tranTypeFile, Path tranCatgFile) throws IOException {
            InMemoryReportLookup lookup = new InMemoryReportLookup();
            for (String line : FixedWidthRecordIo.readRecords(xrefFile, CardXrefRecordCodec.RECORD_LENGTH)) {
                CardXrefEntity xref = CardXrefRecordCodec.parseAscii(line);
                lookup.xrefs.put(xref.getCardNum(), xref);
            }
            for (String line : FixedWidthRecordIo.readRecords(tranTypeFile, TransactionTypeRecordCodec.RECORD_LENGTH)) {
                TransactionTypeEntity tt = TransactionTypeRecordCodec.parseAscii(line);
                lookup.tranTypes.put(tt.getTranType(), tt);
            }
            for (String line : FixedWidthRecordIo.readRecords(tranCatgFile, TransactionCategoryRecordCodec.RECORD_LENGTH)) {
                TransactionCategoryEntity tc = TransactionCategoryRecordCodec.parseAscii(line);
                lookup.tranCatgs.put(new TransactionCategoryId(tc.getTranType(), tc.getTranCatCd()), tc);
            }
            return lookup;
        }

        @Override
        public Optional<CardXrefEntity> findXref(String cardNum) {
            return Optional.ofNullable(xrefs.get(cardNum));
        }

        @Override
        public Optional<TransactionTypeEntity> findTranType(String tranType) {
            return Optional.ofNullable(tranTypes.get(tranType));
        }

        @Override
        public Optional<TransactionCategoryEntity> findTranCatg(TransactionCategoryId id) {
            return Optional.ofNullable(tranCatgs.get(id));
        }
    }
}
