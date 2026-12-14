#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DATA_DIR="${DATA_DIR:-${SCRIPT_DIR}/data}"
RESULTS_DIR="${RESULTS_DIR:-${SCRIPT_DIR}/results}"
BASE_URL="${BASE_URL:-http://localhost:8080}"
SCALE="${SCALE:-1000}"
SEED="${SEED:-20261214}"
DAILY_TRAN_COUNT="${DAILY_TRAN_COUNT:-3000}"
VUS="${VUS:-10}"
DURATION="${DURATION:-30s}"
WRITE_ITERATIONS="${WRITE_ITERATIONS:-20}"
SKIP_GENERATE="${SKIP_GENERATE:-false}"
SKIP_LOAD="${SKIP_LOAD:-false}"
SKIP_BATCH="${SKIP_BATCH:-false}"
K6_DOCKER_IMAGE="${K6_DOCKER_IMAGE:-grafana/k6:0.55.0}"

mkdir -p "${RESULTS_DIR}"

if [[ "${SKIP_GENERATE}" != "true" ]]; then
  echo "[1/4] Generating deterministic x${SCALE} dataset (seed=${SEED})..."
  python3 "${SCRIPT_DIR}/generate_dataset.py" \
    --scale "${SCALE}" \
    --seed "${SEED}" \
    --daily-tran-count "${DAILY_TRAN_COUNT}" \
    --output-dir "${DATA_DIR}"
fi

if [[ "${SKIP_LOAD}" != "true" ]]; then
  echo "[2/4] Loading dataset into PostgreSQL..."
  "${SCRIPT_DIR}/load-dataset.sh" "${DATA_DIR}"
fi

echo "[3/4] Checking CardDemo app health at ${BASE_URL}/actuator/health..."
if ! curl -fsS "${BASE_URL}/actuator/health" | grep -q '"status":"UP"'; then
  echo "ERROR: CardDemo app at ${BASE_URL} is not healthy." >&2
  exit 1
fi

run_k6() {
  local script_rel="$1"
  shift
  if command -v k6 >/dev/null 2>&1; then
    k6 run "$@" "${SCRIPT_DIR}/${script_rel}"
  else
    docker run --rm --network host \
      --user "$(id -u):$(id -g)" \
      -v "${SCRIPT_DIR}:/perf" \
      "${K6_DOCKER_IMAGE}" run "$@" "/perf/${script_rel}"
  fi
}

echo "[4/4] Running k6 online performance baseline..."
if command -v k6 >/dev/null 2>&1; then
  ONLINE_SUMMARY="${RESULTS_DIR}/online-summary.json"
  BATCH_SUMMARY="${RESULTS_DIR}/batch-summary.json"
else
  ONLINE_SUMMARY="/perf/results/online-summary.json"
  BATCH_SUMMARY="/perf/results/batch-summary.json"
fi

run_k6 "k6/online-baseline.js" \
  -e "BASE_URL=${BASE_URL}" \
  -e "SCALE=${SCALE}" \
  -e "VUS=${VUS}" \
  -e "DURATION=${DURATION}" \
  -e "WRITE_ITERATIONS=${WRITE_ITERATIONS}" \
  -e "SUMMARY_OUT=${ONLINE_SUMMARY}"

if [[ "${SKIP_BATCH}" != "true" ]]; then
  echo "Running k6 batch performance baseline..."
  DAILY_TRAN_PATH="${DAILY_TRAN_FILE:-$(cd "${DATA_DIR}" && pwd)/dailytran.txt}"
  run_k6 "k6/batch-baseline.js" \
    -e "BASE_URL=${BASE_URL}" \
    -e "DAILY_TRAN_FILE=${DAILY_TRAN_PATH}" \
    -e "DAILY_TRAN_COUNT=${DAILY_TRAN_COUNT}" \
    -e "SUMMARY_OUT=${BATCH_SUMMARY}"
fi

echo "Baseline run complete. Summaries saved under ${RESULTS_DIR}/"
