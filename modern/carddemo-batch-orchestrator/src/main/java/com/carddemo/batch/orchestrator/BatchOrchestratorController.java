package com.carddemo.batch.orchestrator;

import com.carddemo.batch.orchestrator.gdg.GdgArchiveManager;
import com.carddemo.batch.orchestrator.gdg.GdgGeneration;
import com.carddemo.batch.orchestrator.model.BatchStepResult;
import com.carddemo.batch.orchestrator.model.FullBatchCycleRequest;
import com.carddemo.batch.orchestrator.model.FullBatchCycleResult;
import com.carddemo.batch.orchestrator.model.JobCatalogResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * REST endpoints for triggering the {@code fullBatchCycle} DAG, individual Spring Batch jobs,
 * and inspecting GDG archive generations.
 */
@RestController
@RequestMapping("/api/batch")
public class BatchOrchestratorController {

    private final FullBatchCycleService fullBatchCycleService;
    private final GdgArchiveManager gdgArchiveManager;

    public BatchOrchestratorController(
            FullBatchCycleService fullBatchCycleService,
            GdgArchiveManager gdgArchiveManager) {
        this.fullBatchCycleService = fullBatchCycleService;
        this.gdgArchiveManager = gdgArchiveManager;
    }

    @PostMapping("/full-cycle")
    public ResponseEntity<FullBatchCycleResult> runFullCycle(
            @RequestBody(required = false) FullBatchCycleRequest request) {
        FullBatchCycleResult result = fullBatchCycleService.runFullCycle(
                request != null ? request : FullBatchCycleRequest.empty());
        HttpStatus status = FullBatchCycleService.STATUS_COMPLETED.equals(result.status())
                ? HttpStatus.OK
                : HttpStatus.INTERNAL_SERVER_ERROR;
        return ResponseEntity.status(status).body(result);
    }

    @PostMapping("/jobs/{jobName}")
    public ResponseEntity<BatchStepResult> runSingleJob(
            @PathVariable("jobName") String jobName,
            @RequestBody(required = false) Map<String, String> parameters) {
        BatchStepResult result = fullBatchCycleService.runSingleJob(
                jobName, parameters != null ? parameters : Map.of());
        if (FullBatchCycleService.STATUS_MISSING_BEAN.equals(result.status())) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(result);
        }
        HttpStatus status = FullBatchCycleService.STATUS_COMPLETED.equals(result.status())
                ? HttpStatus.OK
                : HttpStatus.INTERNAL_SERVER_ERROR;
        return ResponseEntity.status(status).body(result);
    }

    @GetMapping("/jobs")
    public ResponseEntity<JobCatalogResponse> listJobs() {
        return ResponseEntity.ok(fullBatchCycleService.getJobCatalog());
    }

    @GetMapping("/gdg/{datasetGroup}")
    public ResponseEntity<List<GdgGeneration>> listGdgGenerations(
            @PathVariable("datasetGroup") String datasetGroup) {
        return ResponseEntity.ok(gdgArchiveManager.listGenerations(datasetGroup));
    }
}
