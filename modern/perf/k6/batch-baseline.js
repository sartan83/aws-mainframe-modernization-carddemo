import http from 'k6/http';
import { check, group } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';
import { parseJsonSafe } from './lib/assertions.js';

const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/+$/, '');
const DAILY_TRAN_FILE = __ENV.DAILY_TRAN_FILE || '/workspace/app/data/ASCII/dailytran.txt';
const BATCH_WORK_DIR = (__ENV.BATCH_WORK_DIR || '/tmp/carddemo-perf-batch').replace(/\/+$/, '');
const BUSINESS_DATE = __ENV.BUSINESS_DATE || '2026-06-15';
const DAILY_TRAN_COUNT = parseInt(__ENV.DAILY_TRAN_COUNT || '0', 10);
const BATCH_ITERATIONS = Math.max(1, parseInt(__ENV.BATCH_ITERATIONS || '1', 10));
const BATCH_MODE = (__ENV.BATCH_MODE || 'full-cycle').toLowerCase();
const JOB_NAME = __ENV.JOB_NAME || 'posttranJob';
const BATCH_TIMEOUT = __ENV.BATCH_TIMEOUT || '10m';
const SUMMARY_OUT = __ENV.SUMMARY_OUT || '';

const JSON_HEADERS = { 'Content-Type': 'application/json', Accept: 'application/json' };

const fullCycleMs = new Trend('batch_full_cycle_ms', true);
const stepTrends = {
  tranbkpJob: new Trend('batch_step_tranbkp_ms', true),
  combtranJob: new Trend('batch_step_combtran_ms', true),
  posttranJob: new Trend('batch_step_posttran_ms', true),
  intcalcJob: new Trend('batch_step_intcalc_ms', true),
  creastmtJob: new Trend('batch_step_creastmt_ms', true),
  tranreptJob: new Trend('batch_step_tranrept_ms', true),
};
const batchRecordsPerSec = new Trend('batch_records_per_sec', false);
const batchSuccessRate = new Rate('batch_success_rate');
const batchCyclesCompleted = new Counter('batch_cycles_completed');

export const options = {
  noCookiesReset: true,
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  scenarios: {
    batch_baseline: {
      executor: 'per-vu-iterations',
      vus: 1,
      iterations: BATCH_ITERATIONS,
      maxDuration: '30m',
    },
  },
  thresholds: {
    http_req_failed: ['rate==0'],
    checks: ['rate==1'],
    batch_success_rate: ['rate==1'],
  },
};

export default function () {
  group('Batch Job Catalog', () => {
    const res = http.get(`${BASE_URL}/api/batch/jobs`, {
      headers: JSON_HEADERS,
      tags: { tx: 'batch_catalog' },
    });
    const body = parseJsonSafe(res);
    const ok = check(res, {
      'batch catalog: HTTP 200': (r) => r.status === 200,
      'batch catalog: valid JSON': () => body !== null,
      'batch catalog: all 6 fullBatchCycle jobs registered': () => {
        if (!body || !body.registeredBeans) return false;
        return [
          'tranbkpJob',
          'combtranJob',
          'posttranJob',
          'intcalcJob',
          'creastmtJob',
          'tranreptJob',
        ].every((job) => body.registeredBeans[job] === true);
      },
    });
    batchSuccessRate.add(ok);
  });

  if (BATCH_MODE === 'single') {
    group(`Single Batch Job (${JOB_NAME})`, () => {
      const payload = {
        businessDate: BUSINESS_DATE,
        dailyTranFile: DAILY_TRAN_FILE,
      };
      const res = http.post(
        `${BASE_URL}/api/batch/jobs/${encodeURIComponent(JOB_NAME)}`,
        JSON.stringify(payload),
        { headers: JSON_HEADERS, timeout: BATCH_TIMEOUT, tags: { tx: `batch_${JOB_NAME}` } },
      );
      const body = parseJsonSafe(res);
      const ok = check(res, {
        [`batch ${JOB_NAME}: HTTP 200`]: (r) => r.status === 200,
        [`batch ${JOB_NAME}: status COMPLETED`]: () =>
          body !== null && body.status === 'COMPLETED',
      });
      batchSuccessRate.add(ok);
      if (body && typeof body.durationMs === 'number') {
        fullCycleMs.add(body.durationMs);
        if (stepTrends[JOB_NAME]) {
          stepTrends[JOB_NAME].add(body.durationMs);
        }
        if (DAILY_TRAN_COUNT > 0 && body.durationMs > 0) {
          batchRecordsPerSec.add((DAILY_TRAN_COUNT * 1000) / body.durationMs);
        }
      }
      if (ok) {
        batchCyclesCompleted.add(1);
      }
    });
    return;
  }

  group('Full Batch Cycle DAG', () => {
    const runTag = `${Date.now()}-${__ITER}`;
    const payload = {
      businessDate: BUSINESS_DATE,
      parameters: {
        dailyTranFile: DAILY_TRAN_FILE,
        backupFile: `${BATCH_WORK_DIR}/tranbkp-${runTag}.txt`,
        combinedFile: `${BATCH_WORK_DIR}/combtran-${runTag}.txt`,
        rejectsFile: `${BATCH_WORK_DIR}/dalyrejs-${runTag}.txt`,
        reportFile: `${BATCH_WORK_DIR}/tranrept-${runTag}.txt`,
        loadToDatabase: 'false',
        startDate: '2026-06-01',
        endDate: '2026-06-30',
      },
    };
    const res = http.post(`${BASE_URL}/api/batch/full-cycle`, JSON.stringify(payload), {
      headers: JSON_HEADERS,
      timeout: BATCH_TIMEOUT,
      tags: { tx: 'batch_full_cycle' },
    });
    const body = parseJsonSafe(res);
    const ok = check(res, {
      'fullBatchCycle: HTTP 200': (r) => r.status === 200,
      'fullBatchCycle: valid JSON': () => body !== null,
      'fullBatchCycle: status COMPLETED': () => body !== null && body.status === 'COMPLETED',
      'fullBatchCycle: all 6 steps COMPLETED': () =>
        body !== null &&
        Array.isArray(body.steps) &&
        body.steps.length === 6 &&
        body.steps.every((s) => s.status === 'COMPLETED'),
    });
    batchSuccessRate.add(ok);

    if (body && typeof body.totalDurationMs === 'number') {
      fullCycleMs.add(body.totalDurationMs);
      if (DAILY_TRAN_COUNT > 0 && body.totalDurationMs > 0) {
        batchRecordsPerSec.add((DAILY_TRAN_COUNT * 1000) / body.totalDurationMs);
      }
    }
    if (body && Array.isArray(body.steps)) {
      for (const step of body.steps) {
        if (stepTrends[step.jobName] && typeof step.durationMs === 'number') {
          stepTrends[step.jobName].add(step.durationMs);
        }
      }
    }
    if (ok) {
      batchCyclesCompleted.add(1);
    }
  });
}

export function handleSummary(data) {
  const out = {};
  if (SUMMARY_OUT) {
    out[SUMMARY_OUT] = JSON.stringify(data, null, 2);
  }
  const metrics = data.metrics || {};
  const cycleAvg = metrics.batch_full_cycle_ms ? Number(metrics.batch_full_cycle_ms.values.avg || 0) : 0;
  const rps = metrics.batch_records_per_sec ? Number(metrics.batch_records_per_sec.values.avg || 0) : 0;
  const completed = metrics.batch_cycles_completed ? Number(metrics.batch_cycles_completed.values.count || 0) : 0;

  out.stdout = [
    '',
    '=== CardDemo k6 Batch Performance Baseline ===',
    `Base URL         : ${BASE_URL}`,
    `Mode             : ${BATCH_MODE}`,
    `Daily Tran File  : ${DAILY_TRAN_FILE}`,
    `Cycles Completed : ${completed}`,
    `Avg Cycle Time   : ${cycleAvg.toFixed(1)} ms`,
    DAILY_TRAN_COUNT > 0 ? `Throughput       : ${rps.toFixed(1)} records/sec (${DAILY_TRAN_COUNT} daily records)` : null,
    '==============================================',
    '',
  ]
    .filter((line) => line !== null)
    .join('\n');
  return out;
}
