package com.carddemo.batch.orchestrator.jobs;

import com.carddemo.data.codec.Comp3Codec;
import com.carddemo.data.codec.ImsPendingAuthUnloadCodec;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.entity.PendingAuthDetailId;
import com.carddemo.data.entity.PendingAuthSummaryEntity;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Port of {@code PAUDBLOD.CBL}, {@code PAUDBUNL.CBL}, and {@code DBUNLDGS.CBL}.
 *
 * <p>Supports loading from either:
 * <ul>
 *   <li>IMS HD Reorganization Unload format ({@code AWS.M2.CARDDEMO.IMSDATA.DBPAUTP0.dat}) via
 *       {@link ImsPendingAuthUnloadCodec#parseUnloadFile(byte[])}</li>
 *   <li>{@code PAUDBUNL}/{@code DBUNLDGS} two-file sequential EBCDIC format:
 *       100-byte {@code PAUTSUM0} root records ({@code OUTFIL1}/{@code PASFILOP}) and
 *       206-byte child records ({@code OUTFIL2}/{@code PADFILOP}: 6-byte {@code S9(11) COMP-3}
 *       {@code ROOT-SEG-KEY} + 200-byte {@code PAUTDTL1} payload).</li>
 * </ul>
 */
@Service
public class ImsPendingAuthTransferService {

    private static final Logger log = LoggerFactory.getLogger(ImsPendingAuthTransferService.class);

    public static final int ROOT_KEY_COMP3_LENGTH = 6;
    public static final int ROOT_RECORD_LENGTH = ImsPendingAuthUnloadCodec.SUMMARY_SEGMENT_LENGTH; // 100
    public static final int CHILD_RECORD_LENGTH = ROOT_KEY_COMP3_LENGTH + ImsPendingAuthUnloadCodec.DETAIL_SEGMENT_LENGTH; // 206

    public record LoadSummary(
            int summariesRead,
            int summariesInserted,
            int summariesSkippedDuplicate,
            int detailsRead,
            int detailsInserted,
            int detailsSkippedDuplicate
    ) {
    }

    public record UnloadSummary(
            Path rootOutputFile,
            Path childOutputFile,
            int summariesWritten,
            int detailsWritten
    ) {
    }

    private final PendingAuthSummaryRepository summaryRepository;
    private final PendingAuthDetailRepository detailRepository;

    public ImsPendingAuthTransferService(
            PendingAuthSummaryRepository summaryRepository,
            PendingAuthDetailRepository detailRepository) {
        this.summaryRepository = summaryRepository;
        this.detailRepository = detailRepository;
    }

    /**
     * Loads an IMS HD Reorganization Unload file ({@code IMSDATA.DBPAUTP0.dat}) into
     * {@code pending_auth_summary} and {@code pending_auth_detail}.
     */
    @Transactional
    public LoadSummary loadFromHdUnloadFile(Path unloadFile) {
        byte[] bytes = readAllBytes(unloadFile);
        ImsPendingAuthUnloadCodec.UnloadDataset dataset = ImsPendingAuthUnloadCodec.parseUnloadFile(bytes);
        return persistDataset(dataset.summaries(), dataset.details());
    }

    /**
     * Loads {@code PAUDBLOD} sequential EBCDIC files ({@code INFILE1} = 100-byte root segments,
     * {@code INFILE2} = 206-byte {@code COMP-3 acctId + 200-byte child segment}).
     */
    @Transactional
    public LoadSummary loadFromSequentialFiles(Path rootFile, Path childFile) {
        List<PendingAuthSummaryEntity> summaries = new ArrayList<>();
        if (rootFile != null) {
            byte[] rootBytes = readAllBytes(rootFile);
            if (rootBytes.length % ROOT_RECORD_LENGTH != 0) {
                throw new IllegalArgumentException(
                        "Root segment file length " + rootBytes.length + " is not a multiple of " + ROOT_RECORD_LENGTH);
            }
            for (int off = 0; off < rootBytes.length; off += ROOT_RECORD_LENGTH) {
                summaries.add(ImsPendingAuthUnloadCodec.parseSummarySegment(rootBytes, off, ROOT_RECORD_LENGTH));
            }
        }

        List<PendingAuthDetailEntity> details = new ArrayList<>();
        if (childFile != null) {
            byte[] childBytes = readAllBytes(childFile);
            if (childBytes.length % CHILD_RECORD_LENGTH != 0) {
                throw new IllegalArgumentException(
                        "Child segment file length " + childBytes.length + " is not a multiple of " + CHILD_RECORD_LENGTH);
            }
            for (int off = 0; off < childBytes.length; off += CHILD_RECORD_LENGTH) {
                long acctId = Comp3Codec.decodeLong(childBytes, off, ROOT_KEY_COMP3_LENGTH);
                details.add(ImsPendingAuthUnloadCodec.parseDetailSegment(
                        acctId, childBytes, off + ROOT_KEY_COMP3_LENGTH, ImsPendingAuthUnloadCodec.DETAIL_SEGMENT_LENGTH));
            }
        }

        return persistDataset(summaries, details);
    }

    /**
     * Unloads {@code pending_auth_summary} and {@code pending_auth_detail} into the
     * {@code PAUDBUNL} / {@code DBUNLDGS} 100-byte root + 206-byte child EBCDIC files.
     */
    @Transactional(readOnly = true)
    public UnloadSummary unloadToSequentialFiles(Path rootOutputFile, Path childOutputFile) {
        List<PendingAuthSummaryEntity> summaries =
                summaryRepository.findAll(Sort.by(Sort.Direction.ASC, "acctId"));

        ByteArrayOutputStream rootOut = new ByteArrayOutputStream();
        ByteArrayOutputStream childOut = new ByteArrayOutputStream();
        int summariesWritten = 0;
        int detailsWritten = 0;

        for (PendingAuthSummaryEntity summary : summaries) {
            byte[] rootRec = ImsPendingAuthUnloadCodec.formatSummarySegment(summary);
            rootOut.writeBytes(rootRec);
            summariesWritten++;

            byte[] rootKeyComp3 = Comp3Codec.encode(BigDecimal.valueOf(summary.getAcctId()), 11, 0);
            List<PendingAuthDetailEntity> details =
                    detailRepository.findByAcctIdOrderByAuthDate9cAscAuthTime9cAsc(summary.getAcctId());
            for (PendingAuthDetailEntity detail : details) {
                childOut.writeBytes(rootKeyComp3);
                childOut.writeBytes(ImsPendingAuthUnloadCodec.formatDetailSegment(detail));
                detailsWritten++;
            }
        }

        writeBytes(rootOutputFile, rootOut.toByteArray());
        writeBytes(childOutputFile, childOut.toByteArray());

        log.info("PAUDBUNL/DBUNLDGS completed: summariesWritten={} detailsWritten={} root={} child={}",
                summariesWritten, detailsWritten, rootOutputFile, childOutputFile);

        return new UnloadSummary(
                rootOutputFile.toAbsolutePath().normalize(),
                childOutputFile.toAbsolutePath().normalize(),
                summariesWritten,
                detailsWritten
        );
    }

    private LoadSummary persistDataset(
            List<PendingAuthSummaryEntity> summaries,
            List<PendingAuthDetailEntity> details) {
        int summariesInserted = 0;
        int summariesSkipped = 0;
        for (PendingAuthSummaryEntity summary : summaries) {
            if (summaryRepository.existsById(summary.getAcctId())) {
                // Mirrors IMS PCB status 'II' (duplicate root segment already in DB)
                summariesSkipped++;
            } else {
                summaryRepository.save(summary);
                summariesInserted++;
            }
        }
        summaryRepository.flush();

        int detailsInserted = 0;
        int detailsSkipped = 0;
        for (PendingAuthDetailEntity detail : details) {
            if (!summaryRepository.existsById(detail.getAcctId())) {
                throw new IllegalStateException(
                        "PAUTSUM0 root segment not found for child PAUTDTL1 acctId=" + detail.getAcctId());
            }
            PendingAuthDetailId id = new PendingAuthDetailId(
                    detail.getAcctId(), detail.getAuthDate9c(), detail.getAuthTime9c());
            if (detailRepository.existsById(id)) {
                // Mirrors IMS PCB status 'II' (duplicate child segment already in DB)
                detailsSkipped++;
            } else {
                detailRepository.save(detail);
                detailsInserted++;
            }
        }
        detailRepository.flush();

        log.info("PAUDBLOD completed: summaries={}/{} (skipped={}) details={}/{} (skipped={})",
                summariesInserted, summaries.size(), summariesSkipped,
                detailsInserted, details.size(), detailsSkipped);

        return new LoadSummary(
                summaries.size(),
                summariesInserted,
                summariesSkipped,
                details.size(),
                detailsInserted,
                detailsSkipped
        );
    }

    private byte[] readAllBytes(Path file) {
        if (file == null || !Files.isRegularFile(file)) {
            throw new IllegalArgumentException("Input file does not exist: " + file);
        }
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read file " + file, e);
        }
    }

    private void writeBytes(Path file, byte[] bytes) {
        try {
            Path parent = file.toAbsolutePath().normalize().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(file, bytes);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write file " + file, e);
        }
    }
}
