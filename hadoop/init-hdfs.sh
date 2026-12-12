#!/usr/bin/env bash
set -euo pipefail

HDFS=/opt/hadoop/bin/hdfs

for attempt in $(seq 1 60); do
  report="$($HDFS dfsadmin -report 2>/dev/null || true)"
  if grep -q 'Live datanodes (3)' <<< "$report"; then
    break
  fi
  if [[ "$attempt" == "60" ]]; then
    echo "Expected 3 live DataNodes after 120 seconds" >&2
    echo "$report" >&2
    exit 1
  fi
  sleep 2
done

$HDFS dfsadmin -safemode wait
$HDFS dfs -mkdir -p /ddia/input /ddia/output
$HDFS dfs -put -f /data/events.csv /ddia/input/events.csv
$HDFS dfs -ls -h /ddia/input/events.csv
$HDFS fsck /ddia/input/events.csv -files -blocks -locations