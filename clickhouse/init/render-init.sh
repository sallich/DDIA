#!/bin/sh
set -eu

: "${CH_PARTITION_BY:?CH_PARTITION_BY is required}"
: "${CH_ORDER_BY:?CH_ORDER_BY is required}"
: "${CLICKHOUSE_DEFAULT_PASSWORD:?CLICKHOUSE_DEFAULT_PASSWORD is required}"
: "${CLICKHOUSE_ANALYST_PASSWORD:?CLICKHOUSE_ANALYST_PASSWORD is required}"

default_hash="$(printf '%s' "$CLICKHOUSE_DEFAULT_PASSWORD" | sha256sum | cut -d' ' -f1)"
analyst_hash="$(printf '%s' "$CLICKHOUSE_ANALYST_PASSWORD" | sha256sum | cut -d' ' -f1)"
template_dir="${TEMPLATE_DIR:-/templates}"
output_dir="${OUTPUT_DIR:-/out}"
mkdir -p "$output_dir"

sed \
  -e "s|{{PARTITION_BY}}|$CH_PARTITION_BY|g" \
  -e "s|{{ORDER_BY}}|$CH_ORDER_BY|g" \
  "$template_dir/01_schema.sql.template" > "$output_dir/01_schema.sql"

sed \
  -e "s|{{DEFAULT_PASSWORD_SHA256}}|$default_hash|g" \
  -e "s|{{ANALYST_PASSWORD_SHA256}}|$analyst_hash|g" \
  "$template_dir/02_users.sql.template" > "$output_dir/02_users.sql"

cp "$template_dir/03_seed.sql" "$output_dir/03_seed.sql"