#!/usr/bin/env bash
set -euo pipefail

DATA_DIR="${1:-modern/perf/data}"
PGHOST="${PGHOST:-localhost}"
PGPORT="${PGPORT:-5432}"
PGDATABASE="${PGDATABASE:-carddemo}"
PGUSER="${PGUSER:-carddemo}"
PGPASSWORD="${PGPASSWORD:-carddemo}"
DOCKER_PG_CONTAINER="${DOCKER_PG_CONTAINER:-}"

if [[ ! -f "${DATA_DIR}/load.sql" ]]; then
  echo "ERROR: ${DATA_DIR}/load.sql not found. Run generate_dataset.py first." >&2
  exit 1
fi

ABS_DATA_DIR="$(cd "${DATA_DIR}" && pwd)"

if [[ -n "${DOCKER_PG_CONTAINER}" ]]; then
  echo "Loading dataset from ${ABS_DATA_DIR} into Docker PostgreSQL container '${DOCKER_PG_CONTAINER}'..."
  docker cp "${ABS_DATA_DIR}/." "${DOCKER_PG_CONTAINER}:/tmp/carddemo-perf-data/"
  docker exec -e PGPASSWORD="${PGPASSWORD}" "${DOCKER_PG_CONTAINER}" \
    bash -c "cd /tmp/carddemo-perf-data && psql -v ON_ERROR_STOP=1 -U '${PGUSER}' -d '${PGDATABASE}' -f load.sql"
elif command -v psql >/dev/null 2>&1; then
  echo "Loading dataset from ${ABS_DATA_DIR} into PostgreSQL ${PGHOST}:${PGPORT}/${PGDATABASE}..."
  (cd "${ABS_DATA_DIR}" && PGPASSWORD="${PGPASSWORD}" psql \
    -v ON_ERROR_STOP=1 \
    -h "${PGHOST}" -p "${PGPORT}" -U "${PGUSER}" -d "${PGDATABASE}" \
    -f load.sql)
else
  echo "Loading dataset via ephemeral postgres:16-alpine container..."
  docker run --rm --network host \
    -e PGPASSWORD="${PGPASSWORD}" \
    -v "${ABS_DATA_DIR}:/data:ro" \
    -w /data \
    postgres:16-alpine \
    psql -v ON_ERROR_STOP=1 -h "${PGHOST}" -p "${PGPORT}" -U "${PGUSER}" -d "${PGDATABASE}" -f load.sql
fi

echo "Dataset load complete."
