package com.carddemo.batch.orchestrator;

import com.carddemo.batch.orchestrator.jobs.ImsPendingAuthTransferService;
import com.carddemo.batch.orchestrator.model.BatchStepResult;
import com.carddemo.data.codec.Comp3Codec;
import com.carddemo.data.codec.ImsPendingAuthUnloadCodec;
import com.carddemo.data.entity.PendingAuthDetailEntity;
import com.carddemo.data.repository.PendingAuthDetailRepository;
import com.carddemo.data.repository.PendingAuthSummaryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImsPendingAuthLoadUnloadJobTest extends AbstractBatchOrchestratorIntegrationTest {

    @Autowired
    FullBatchCycleService fullBatchCycleService;

    @Autowired
    PendingAuthSummaryRepository summaryRepository;

    @Autowired
    PendingAuthDetailRepository detailRepository;

    @TempDir
    Path tempDir;

    @BeforeEach
    void cleanTables() {
        detailRepository.deleteAll();
        summaryRepository.deleteAll();
    }

    @Test
    void loadsRealImsUnloadFileSkipsDuplicatesUnloadsAndRoundTrips() throws IOException {
        Path repoRoot = findRepoRoot();
        Path imsDat = repoRoot.resolve(
                "app/app-authorization-ims-db2-mq/data/EBCDIC/AWS.M2.CARDDEMO.IMSDATA.DBPAUTP0.dat");
        assertTrue(Files.isRegularFile(imsDat), "Sample IMS unload file must exist: " + imsDat);

        // 1. Load real HD Unload file via paudblodJob
        BatchStepResult loadResult = fullBatchCycleService.runSingleJob("paudblodJob", Map.of(
                "unloadFile", imsDat.toString()
        ));
        assertEquals(FullBatchCycleService.STATUS_COMPLETED, loadResult.status());
        assertEquals(21, loadResult.metrics().get("summariesInserted"));
        assertEquals(202, loadResult.metrics().get("detailsInserted"));
        assertEquals(21, summaryRepository.count());
        assertEquals(202, detailRepository.count());

        // 2. Re-run paudblodJob -> idempotent duplicate skipping (IMS PCB status 'II')
        BatchStepResult duplicateLoad = fullBatchCycleService.runSingleJob("paudblodJob", Map.of(
                "unloadFile", imsDat.toString()
        ));
        assertEquals(FullBatchCycleService.STATUS_COMPLETED, duplicateLoad.status());
        assertEquals(0, duplicateLoad.metrics().get("summariesInserted"));
        assertEquals(21, duplicateLoad.metrics().get("summariesSkippedDuplicate"));
        assertEquals(0, duplicateLoad.metrics().get("detailsInserted"));
        assertEquals(202, duplicateLoad.metrics().get("detailsSkippedDuplicate"));

        // 3. Unload via paudbunlJob (PAUDBUNL 100-byte root + 206-byte child)
        Path rootFile = tempDir.resolve("PAUTDB.ROOT.FILEO");
        Path childFile = tempDir.resolve("PAUTDB.CHILD.FILEO");
        BatchStepResult unloadResult = fullBatchCycleService.runSingleJob("paudbunlJob", Map.of(
                "rootOutputFile", rootFile.toString(),
                "childOutputFile", childFile.toString()
        ));
        assertEquals(FullBatchCycleService.STATUS_COMPLETED, unloadResult.status());
        assertEquals(21, unloadResult.metrics().get("summariesWritten"));
        assertEquals(202, unloadResult.metrics().get("detailsWritten"));
        assertEquals(21L * ImsPendingAuthTransferService.ROOT_RECORD_LENGTH, Files.size(rootFile));
        assertEquals(202L * ImsPendingAuthTransferService.CHILD_RECORD_LENGTH, Files.size(childFile));
        assertTrue(unloadResult.outputArtifacts().contains(rootFile.toAbsolutePath().normalize().toString()));
        assertTrue(unloadResult.outputArtifacts().contains(childFile.toAbsolutePath().normalize().toString()));

        // 4. Also verify DBUNLDGS GSAM mode output naming
        BatchStepResult gsamResult = fullBatchCycleService.runSingleJob("paudbunlJob", Map.of(
                "mode", "gsam",
                "outputDir", tempDir.resolve("gsam-out").toString()
        ));
        assertEquals(FullBatchCycleService.STATUS_COMPLETED, gsamResult.status());
        assertTrue(Files.isRegularFile(tempDir.resolve("gsam-out/PAUTDB.ROOT.GSAM")));
        assertTrue(Files.isRegularFile(tempDir.resolve("gsam-out/PAUTDB.CHILD.GSAM")));

        // 5. Clear DB and reload from sequential PAUDBUNL files via paudblodJob
        detailRepository.deleteAll();
        summaryRepository.deleteAll();
        assertEquals(0, summaryRepository.count());

        BatchStepResult reloadResult = fullBatchCycleService.runSingleJob("paudblodJob", Map.of(
                "rootFile", rootFile.toString(),
                "childFile", childFile.toString()
        ));
        assertEquals(FullBatchCycleService.STATUS_COMPLETED, reloadResult.status());
        assertEquals(21, reloadResult.metrics().get("summariesInserted"));
        assertEquals(202, reloadResult.metrics().get("detailsInserted"));
        assertEquals(21, summaryRepository.count());
        assertEquals(202, detailRepository.count());
    }

    @Test
    void failsWhenChildReferencesMissingRootSegment() throws IOException {
        PendingAuthDetailEntity orphan = new PendingAuthDetailEntity();
        orphan.setAcctId(99999999999L);
        orphan.setAuthDate9c(73900);
        orphan.setAuthTime9c(123456);
        orphan.setAuthRespCode("00");
        orphan.setTransactionAmt(new BigDecimal("10.00"));
        orphan.setApprovedAmt(new BigDecimal("10.00"));
        orphan.setCardNum("4000000000000009");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(Comp3Codec.encode(BigDecimal.valueOf(99999999999L), 11, 0));
        out.writeBytes(ImsPendingAuthUnloadCodec.formatDetailSegment(orphan));
        Path orphanChildFile = tempDir.resolve("orphan-child.dat");
        Files.write(orphanChildFile, out.toByteArray());

        BatchStepResult result = fullBatchCycleService.runSingleJob("paudblodJob", Map.of(
                "childFile", orphanChildFile.toString()
        ));
        assertEquals(FullBatchCycleService.STATUS_FAILED, result.status());
        assertNotNull(result.errorMessage());
        assertTrue(result.errorMessage().contains("PAUTSUM0 root segment not found"));
    }

    private static Path findRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("app/app-authorization-ims-db2-mq"))) {
            dir = dir.getParent();
        }
        assertNotNull(dir, "Could not locate repository root");
        return dir;
    }
}
