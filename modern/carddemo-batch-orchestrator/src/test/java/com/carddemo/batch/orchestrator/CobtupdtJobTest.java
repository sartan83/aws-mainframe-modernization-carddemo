package com.carddemo.batch.orchestrator;

import com.carddemo.batch.orchestrator.jobs.CobtupdtBatchService;
import com.carddemo.batch.orchestrator.model.BatchStepResult;
import com.carddemo.data.codec.EbcdicCodec;
import com.carddemo.data.entity.TransactionCategoryEntity;
import com.carddemo.data.entity.TransactionTypeEntity;
import com.carddemo.data.repository.TransactionCategoryRepository;
import com.carddemo.data.repository.TransactionTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CobtupdtJobTest extends AbstractBatchOrchestratorIntegrationTest {

    @Autowired
    FullBatchCycleService fullBatchCycleService;

    @Autowired
    TransactionTypeRepository transactionTypeRepository;

    @Autowired
    TransactionCategoryRepository transactionCategoryRepository;

    @TempDir
    Path tempDir;

    @BeforeEach
    void cleanTables() {
        transactionCategoryRepository.deleteAll();
        transactionTypeRepository.deleteAll();
    }

    @Test
    void processesAddUpdateDeleteAndCommentRecords() throws IOException {
        transactionTypeRepository.save(new TransactionTypeEntity("01", "Original Purchase"));
        transactionTypeRepository.save(new TransactionTypeEntity("02", "To Be Deleted"));

        Path inpFile = tempDir.resolve("inpfile.txt");
        Files.write(inpFile, List.of(
                "* Comment line ignored by COBTUPDT",
                "A03Cash Advance                                      ",
                "U01Updated Purchase Description                      ",
                "D02                                                  "
        ));

        BatchStepResult result = fullBatchCycleService.runSingleJob("cobtupdtJob", Map.of(
                "inputFile", inpFile.toString()
        ));

        assertEquals(FullBatchCycleService.STATUS_COMPLETED, result.status());
        assertEquals(3, result.metrics().get("recordsProcessed"));
        assertEquals(1, result.metrics().get("inserted"));
        assertEquals(1, result.metrics().get("updated"));
        assertEquals(1, result.metrics().get("deleted"));
        assertEquals(1, result.metrics().get("commentsIgnored"));

        assertEquals("Updated Purchase Description", transactionTypeRepository.findById("01").orElseThrow().getTranTypeDesc());
        assertFalse(transactionTypeRepository.existsById("02"));
        assertEquals("Cash Advance", transactionTypeRepository.findById("03").orElseThrow().getTranTypeDesc());
    }

    @Test
    void supportsFixed53ByteEbcdicInputFile() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] rec = new byte[CobtupdtBatchService.FIXED_RECORD_LENGTH];
        EbcdicCodec.writeFixed(rec, 0, CobtupdtBatchService.FIXED_RECORD_LENGTH, "A09EBCDIC Balance Transfer");
        out.writeBytes(rec);

        Path ebcdicFile = tempDir.resolve("inpfile.ebcdic");
        Files.write(ebcdicFile, out.toByteArray());

        BatchStepResult result = fullBatchCycleService.runSingleJob("cobtupdtJob", Map.of(
                "inputFile", ebcdicFile.toString(),
                "encoding", "CP037"
        ));

        assertEquals(FullBatchCycleService.STATUS_COMPLETED, result.status());
        assertEquals("EBCDIC Balance Transfer", transactionTypeRepository.findById("09").orElseThrow().getTranTypeDesc());
    }

    @Test
    void enforcesTrancatgForeignKeyOnDeleteAndSupportsOptionalCascade() throws IOException {
        transactionTypeRepository.save(new TransactionTypeEntity("05", "Fee"));
        transactionCategoryRepository.save(new TransactionCategoryEntity("05", 1, "Late Fee"));

        Path deleteFile = tempDir.resolve("delete-05.txt");
        Files.writeString(deleteFile, "D05\n");

        // Default: fails with SQLCODE -532 referential constraint violation
        BatchStepResult restricted = fullBatchCycleService.runSingleJob("cobtupdtJob", Map.of(
                "inputFile", deleteFile.toString()
        ));
        assertEquals(FullBatchCycleService.STATUS_FAILED, restricted.status());
        assertNotNull(restricted.errorMessage());
        assertTrue(restricted.errorMessage().contains("-532"));
        assertTrue(transactionTypeRepository.existsById("05"));

        // With cascadeCategories=true: deletes child trancatg rows then trantype
        BatchStepResult cascaded = fullBatchCycleService.runSingleJob("cobtupdtJob", Map.of(
                "inputFile", deleteFile.toString(),
                "cascadeCategories", "true"
        ));
        assertEquals(FullBatchCycleService.STATUS_COMPLETED, cascaded.status());
        assertEquals(1, cascaded.metrics().get("deleted"));
        assertEquals(1, cascaded.metrics().get("categoriesDeleted"));
        assertFalse(transactionTypeRepository.existsById("05"));
        assertEquals(0, transactionCategoryRepository.count());
    }

    @Test
    void rejectsInvalidActionCodeAndMissingUpdateTarget() throws IOException {
        Path badAction = tempDir.resolve("bad-action.txt");
        Files.writeString(badAction, "X01Invalid Action\n");

        BatchStepResult r1 = fullBatchCycleService.runSingleJob("cobtupdtJob", Map.of(
                "inputFile", badAction.toString()
        ));
        assertEquals(FullBatchCycleService.STATUS_FAILED, r1.status());
        assertTrue(r1.errorMessage().contains("ERROR: TYPE NOT VALID"));

        Path missingUpdate = tempDir.resolve("missing-update.txt");
        Files.writeString(missingUpdate, "U99Missing Type\n");

        BatchStepResult r2 = fullBatchCycleService.runSingleJob("cobtupdtJob", Map.of(
                "inputFile", missingUpdate.toString()
        ));
        assertEquals(FullBatchCycleService.STATUS_FAILED, r2.status());
        assertTrue(r2.errorMessage().contains("No records found."));
    }
}
