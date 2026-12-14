package com.carddemo.batch.orchestrator;

import com.carddemo.batch.orchestrator.gdg.GdgArchiveManager;
import com.carddemo.batch.orchestrator.gdg.GdgGeneration;
import com.carddemo.batch.orchestrator.model.BatchStepResult;
import com.carddemo.batch.orchestrator.model.FullBatchCycleRequest;
import com.carddemo.batch.orchestrator.model.FullBatchCycleResult;
import com.carddemo.batch.orchestrator.model.JobCatalogResponse;
import com.carddemo.common.CardDemoClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.StepExecution;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CA-7 / Control-M batch orchestrator replacing {@code app/scheduler/CardDemo.ca7},
 * {@code app/scheduler/CardDemo.controlm}, and {@code scripts/run_full_batch.sh}.
 *
 * <p>Executes the exact ordered {@code fullBatchCycle} DAG:
 * {@code tranbkpJob -> combtranJob -> posttranJob -> intcalcJob -> creastmtJob -> tranreptJob},
 * resolving {@link Job} beans by name from {@link ApplicationContext} and launching each step
 * through Spring Batch {@link JobLauncher} with GDG-versioned output directories.
 */
@Service
public class FullBatchCycleService {

    private static final Logger log = LoggerFactory.getLogger(FullBatchCycleService.class);

    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_MISSING_BEAN = "MISSING_BEAN";
    public static final String STATUS_SKIPPED = "SKIPPED";

    /**
     * Exact ordered DAG for {@code fullBatchCycle}.
     */
    public static final List<String> FULL_CYCLE_JOB_ORDER = List.of(
            "tranbkpJob",
            "combtranJob",
            "posttranJob",
            "intcalcJob",
            "creastmtJob",
            "tranreptJob"
    );

    /**
     * Optional batch jobs ported in {@code full-all-modules} scope.
     */
    public static final List<String> OPTIONAL_JOB_NAMES = List.of(
            "cbpaup0cJob",
            "paudblodJob",
            "paudbunlJob",
            "cobtupdtJob"
    );

    private static final Set<String> ARTIFACT_CONTEXT_KEYS = Set.of(
            "outputFile",
            "outputPath",
            "rootOutputFile",
            "childOutputFile",
            "statementTxtFile",
            "statementHtmlFile",
            "reportFile",
            "backupFile"
    );

    private final ApplicationContext applicationContext;
    private final JobLauncher jobLauncher;
    private final GdgArchiveManager gdgArchiveManager;
    private final CardDemoClock clock;

    public FullBatchCycleService(
            ApplicationContext applicationContext,
            JobLauncher jobLauncher,
            GdgArchiveManager gdgArchiveManager,
            CardDemoClock clock) {
        this.applicationContext = applicationContext;
        this.jobLauncher = jobLauncher;
        this.gdgArchiveManager = gdgArchiveManager;
        this.clock = clock;
    }

    /**
     * Executes the ordered {@code fullBatchCycle} DAG with default request parameters.
     */
    public FullBatchCycleResult runFullCycle() {
        return runFullCycle(FullBatchCycleRequest.empty());
    }

    /**
     * Executes the ordered {@code fullBatchCycle} DAG:
     * {@code tranbkpJob -> combtranJob -> posttranJob -> intcalcJob -> creastmtJob -> tranreptJob}.
     *
     * <p>Mirrors CA-7 / Control-M {@code INCOND}/{@code OUTCOND} dependency gating:
     * if any step fails or its {@link Job} bean is missing, downstream steps are marked
     * {@code SKIPPED} and the cycle terminates with status {@code FAILED}.
     */
    public FullBatchCycleResult runFullCycle(FullBatchCycleRequest request) {
        FullBatchCycleRequest effective = request != null ? request : FullBatchCycleRequest.empty();
        String runId = UUID.randomUUID().toString();
        String businessDate = (effective.businessDate() != null && !effective.businessDate().isBlank())
                ? effective.businessDate().trim()
                : clock.formattedDateYyyyMmDd();
        Map<String, String> extraParams = effective.parameters() != null ? effective.parameters() : Map.of();

        long cycleStartNanos = System.nanoTime();
        GdgGeneration cycleGdg = gdgArchiveManager.allocateNextGeneration("FULLBATCH");
        log.info("Starting fullBatchCycle runId={} businessDate={} gdg={}", runId, businessDate, cycleGdg.generationId());

        List<BatchStepResult> stepResults = new ArrayList<>();
        Set<String> allArtifacts = new LinkedHashSet<>();
        String failedJobName = null;

        for (String jobName : FULL_CYCLE_JOB_ORDER) {
            if (failedJobName != null) {
                stepResults.add(new BatchStepResult(
                        jobName,
                        null,
                        STATUS_SKIPPED,
                        STATUS_SKIPPED,
                        0L,
                        null,
                        null,
                        List.of(),
                        Map.of(),
                        "Skipped due to upstream failure in " + failedJobName
                ));
                continue;
            }

            Map<String, String> stepParams = new LinkedHashMap<>(extraParams);
            stepParams.put("businessDate", businessDate);
            stepParams.put("cycleRunId", runId);
            stepParams.put("cycleOutputDir", cycleGdg.path().toString());
            stepParams.put("cycleGdgGeneration", cycleGdg.generationId());

            BatchStepResult stepResult = executeJobBean(jobName, runId, businessDate, stepParams);
            stepResults.add(stepResult);
            allArtifacts.addAll(stepResult.outputArtifacts());

            if (!STATUS_COMPLETED.equals(stepResult.status())) {
                failedJobName = jobName;
                log.warn("Stopping fullBatchCycle runId={} after failure in job={} status={}",
                        runId, jobName, stepResult.status());
            }
        }

        allArtifacts.addAll(gdgArchiveManager.listArtifactPaths(cycleGdg.path()));
        long totalDurationMs = (System.nanoTime() - cycleStartNanos) / 1_000_000L;
        String overallStatus = failedJobName == null ? STATUS_COMPLETED : STATUS_FAILED;

        log.info("Completed fullBatchCycle runId={} status={} totalDurationMs={} artifacts={}",
                runId, overallStatus, totalDurationMs, allArtifacts.size());

        return new FullBatchCycleResult(
                runId,
                businessDate,
                overallStatus,
                totalDurationMs,
                cycleGdg.generationId(),
                cycleGdg.path().toString(),
                List.copyOf(stepResults),
                List.copyOf(allArtifacts)
        );
    }

    /**
     * Triggers a single Spring Batch {@link Job} bean by name from {@link ApplicationContext}.
     */
    public BatchStepResult runSingleJob(String jobName, Map<String, String> parameters) {
        if (jobName == null || jobName.isBlank()) {
            throw new IllegalArgumentException("jobName must not be blank");
        }
        String runId = UUID.randomUUID().toString();
        Map<String, String> effectiveParams = parameters != null ? new LinkedHashMap<>(parameters) : new LinkedHashMap<>();
        String businessDate = effectiveParams.getOrDefault("businessDate", clock.formattedDateYyyyMmDd());
        return executeJobBean(jobName.trim(), runId, businessDate, effectiveParams);
    }

    /**
     * Returns the full-cycle DAG definition, optional job names, and which {@link Job} beans
     * are currently registered in the Spring {@link ApplicationContext}.
     */
    public JobCatalogResponse getJobCatalog() {
        Map<String, Boolean> registered = new LinkedHashMap<>();
        for (String name : FULL_CYCLE_JOB_ORDER) {
            registered.put(name, isJobBeanRegistered(name));
        }
        for (String name : OPTIONAL_JOB_NAMES) {
            registered.put(name, isJobBeanRegistered(name));
        }
        for (String name : applicationContext.getBeanNamesForType(Job.class)) {
            registered.putIfAbsent(name, true);
        }
        return new JobCatalogResponse(FULL_CYCLE_JOB_ORDER, OPTIONAL_JOB_NAMES, registered);
    }

    public boolean isJobBeanRegistered(String jobName) {
        if (!applicationContext.containsBean(jobName)) {
            return false;
        }
        return applicationContext.isTypeMatch(jobName, Job.class);
    }

    private BatchStepResult executeJobBean(
            String jobName,
            String runId,
            String businessDate,
            Map<String, String> params) {
        long startNanos = System.nanoTime();
        if (!isJobBeanRegistered(jobName)) {
            long elapsed = (System.nanoTime() - startNanos) / 1_000_000L;
            return new BatchStepResult(
                    jobName,
                    null,
                    STATUS_MISSING_BEAN,
                    STATUS_MISSING_BEAN,
                    elapsed,
                    null,
                    null,
                    List.of(),
                    Map.of(),
                    "Spring Batch Job bean '" + jobName + "' is not registered in ApplicationContext"
            );
        }

        String datasetGroup = datasetGroupForJob(jobName);
        GdgGeneration gdgGen = null;
        Path stepOutputDir;
        if (params.containsKey("outputDir") && !params.get("outputDir").isBlank()) {
            stepOutputDir = Path.of(params.get("outputDir")).toAbsolutePath().normalize();
        } else {
            gdgGen = gdgArchiveManager.allocateNextGeneration(datasetGroup);
            stepOutputDir = gdgGen.path();
        }

        Job job = applicationContext.getBean(jobName, Job.class);
        JobParametersBuilder builder = new JobParametersBuilder()
                .addString("runId", runId)
                .addString("jobBeanName", jobName)
                .addString("businessDate", businessDate)
                .addString("outputDir", stepOutputDir.toString());
        if (gdgGen != null) {
            builder.addString("gdgGeneration", gdgGen.generationId());
        }
        for (Map.Entry<String, String> entry : params.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key != null && !key.isBlank() && value != null
                    && !key.equals("runId") && !key.equals("jobBeanName")
                    && !key.equals("businessDate") && !key.equals("outputDir")
                    && !key.equals("gdgGeneration")) {
                builder.addString(key, value);
            }
        }
        JobParameters jobParameters = builder.toJobParameters();

        try {
            JobExecution execution = jobLauncher.run(job, jobParameters);
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            BatchStatus batchStatus = execution.getStatus();
            String status = batchStatus == BatchStatus.COMPLETED ? STATUS_COMPLETED : batchStatus.name();
            String exitCode = execution.getExitStatus() != null ? execution.getExitStatus().getExitCode() : status;
            List<String> artifacts = collectArtifacts(execution, stepOutputDir);
            Map<String, Object> metrics = collectMetrics(execution);
            String errorMessage = extractErrorMessage(execution);

            return new BatchStepResult(
                    jobName,
                    execution.getId(),
                    status,
                    exitCode,
                    durationMs,
                    gdgGen != null ? gdgGen.generationId() : null,
                    stepOutputDir.toString(),
                    artifacts,
                    metrics,
                    errorMessage
            );
        } catch (Exception ex) {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            log.error("Batch job '{}' failed with exception", jobName, ex);
            return new BatchStepResult(
                    jobName,
                    null,
                    STATUS_FAILED,
                    STATUS_FAILED,
                    durationMs,
                    gdgGen != null ? gdgGen.generationId() : null,
                    stepOutputDir.toString(),
                    gdgArchiveManager.listArtifactPaths(stepOutputDir),
                    Map.of(),
                    ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName()
            );
        }
    }

    private List<String> collectArtifacts(JobExecution execution, Path outputDir) {
        Set<String> artifacts = new LinkedHashSet<>(gdgArchiveManager.listArtifactPaths(outputDir));
        collectArtifactsFromContext(execution.getExecutionContext(), artifacts);
        for (StepExecution stepExecution : execution.getStepExecutions()) {
            collectArtifactsFromContext(stepExecution.getExecutionContext(), artifacts);
        }
        return List.copyOf(artifacts);
    }

    private void collectArtifactsFromContext(ExecutionContext ctx, Set<String> target) {
        if (ctx == null) {
            return;
        }
        for (String key : ARTIFACT_CONTEXT_KEYS) {
            if (ctx.containsKey(key)) {
                Object val = ctx.get(key);
                if (val instanceof String s && !s.isBlank()) {
                    target.add(s);
                }
            }
        }
        if (ctx.containsKey("outputFiles")) {
            Object val = ctx.get("outputFiles");
            if (val instanceof Collection<?> col) {
                for (Object item : col) {
                    if (item instanceof String s && !s.isBlank()) {
                        target.add(s);
                    }
                }
            } else if (val instanceof String s && !s.isBlank()) {
                for (String part : s.split(",")) {
                    if (!part.isBlank()) {
                        target.add(part.trim());
                    }
                }
            }
        }
    }

    private Map<String, Object> collectMetrics(JobExecution execution) {
        Map<String, Object> metrics = new LinkedHashMap<>();
        for (StepExecution step : execution.getStepExecutions()) {
            ExecutionContext ctx = step.getExecutionContext();
            if (ctx == null) {
                continue;
            }
            for (Map.Entry<String, Object> entry : ctx.entrySet()) {
                Object val = entry.getValue();
                if (val instanceof Number || val instanceof Boolean) {
                    metrics.put(entry.getKey(), val);
                }
            }
        }
        return metrics;
    }

    private String extractErrorMessage(JobExecution execution) {
        if (execution.getStatus() == BatchStatus.COMPLETED) {
            return null;
        }
        List<Throwable> failures = execution.getAllFailureExceptions();
        if (!failures.isEmpty()) {
            Throwable first = failures.get(0);
            return first.getMessage() != null ? first.getMessage() : first.getClass().getSimpleName();
        }
        if (execution.getExitStatus() != null && !execution.getExitStatus().getExitDescription().isBlank()) {
            return execution.getExitStatus().getExitDescription();
        }
        return "Job finished with status " + execution.getStatus();
    }

    private static String datasetGroupForJob(String jobName) {
        String base = jobName.endsWith("Job") && jobName.length() > 3
                ? jobName.substring(0, jobName.length() - 3)
                : jobName;
        return base.toUpperCase(Locale.ROOT);
    }
}
