#!/usr/bin/env bash
set -euo pipefail

mode="${1:?Usage: run-mapreduce.sh <with-combiner|no-combiner>}"
case "$mode" in
  with-combiner | no-combiner)
    ;;
  *)
    echo "Unknown mode: $mode" >&2
    exit 2
    ;;
esac

HADOOP=/opt/hadoop/bin/hadoop
HDFS=/opt/hadoop/bin/hdfs
JOB_JAR="${JOB_JAR:-/opt/hw4/lib/ddia-hw4-mapreduce-0.1.0-SNAPSHOT.jar}"
INPUT_PATH="${INPUT_PATH:-/ddia/input/events.csv}"
OUTPUT_PATH="${OUTPUT_PATH:-/ddia/output/event-stats-$mode}"
RESULTS_DIR="${RESULTS_DIR:-/opt/hw4/experiments}"
LOG_FILE="${LOG_FILE:-$RESULTS_DIR/mapreduce-$mode.log}"
job_args=("$INPUT_PATH" "$OUTPUT_PATH")
if [[ "$mode" == "no-combiner" ]]; then
  job_args+=(--no-combiner)
fi

mkdir -p "$RESULTS_DIR"
: > "$LOG_FILE"

run() {
  "$@" 2>&1 | tee -a "$LOG_FILE"
  return "${PIPESTATUS[0]}"
}

run echo "MapReduce mode: $mode"
run "$HDFS" dfs -rm -r -f "$OUTPUT_PATH"
run "$HADOOP" jar "$JOB_JAR" ru.itmo.ddia.hw4.mapreduce.EventStatsJob "${job_args[@]}"
run "$HDFS" dfs -cat "$OUTPUT_PATH/part-r-00000"