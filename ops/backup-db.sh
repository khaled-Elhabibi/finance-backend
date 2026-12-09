#!/usr/bin/env bash
# Nightly database backup: dump the finance database and copy it to the receipts bucket.
# Run on the VM as a user that can run pg_dump for the database (for example via cron).
#   DB_NAME        database to dump (default: finance)
#   BACKUP_BUCKET  bucket to copy the dump to (default: personal_finance_tracke)
set -euo pipefail

# cron runs with PATH=/usr/bin:/bin; gcloud lives in /snap/bin on Ubuntu GCE images,
# and in /usr/lib/google-cloud-sdk/bin for apt installs. pg_dump is in /usr/bin on Debian/Ubuntu.
export PATH="$PATH:/usr/local/bin:/snap/bin:/usr/lib/google-cloud-sdk/bin"

db="${DB_NAME:-finance}"
bucket="${BACKUP_BUCKET:-personal_finance_tracke}"
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
tmp="$(mktemp "${TMPDIR:-/tmp}/finance-backup.XXXXXX")"
trap 'rm -f "$tmp"' EXIT

pg_dump -Fc "$db" > "$tmp"
gcloud storage cp "$tmp" "gs://${bucket}/db-backups/${db}-${stamp}.dump"
