#!/usr/bin/env bash
# Copies the data of ./start.sh into the cluster. It REPLACES all data in the cluster.
set -euo pipefail
cd "$(dirname "$0")/.."

kube() { kubectl --context kind-kinora --namespace kinora "$@"; }

read -rp "This replaces all Kinora data in the cluster. Type yes to continue: " answer
[ "$answer" = yes ] || exit 1

# The full copy is made first, so a broken copy never reaches the cluster. Only this user can read the file.
copy=$(mktemp)
trap 'rm -f "$copy"; kube scale deployment/backend --replicas=2' EXIT
docker compose up -d --wait database
docker compose exec -T database pg_dump -U garmin --no-owner garmin > "$copy"

kube scale deployment/backend --replicas=0
kube wait --for=delete pod -l app=backend --timeout=60s
# One transaction: after an error, the old data in the cluster is still there.
{ echo 'DROP SCHEMA public CASCADE; CREATE SCHEMA public;'; cat "$copy"; } \
    | kube exec -i database-0 -- psql -q -U garmin -d garmin --single-transaction -v ON_ERROR_STOP=1 >/dev/null
echo "The data is in the cluster."
