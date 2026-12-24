#!/usr/bin/env bash
# Creates or starts the local cluster and its Secret. You can run it again at any time.
set -euo pipefail
cd "$(dirname "$0")/.."

[ -f .env ] || { echo "Run ./start.sh once first. It creates the .env file."; exit 1; }

if kind get clusters 2>/dev/null | grep -qx kinora; then
    docker start kinora-control-plane >/dev/null
else
    kind create cluster --config k8s/cluster.yaml
fi

# The context is always written out, so these commands cannot change another cluster.
kube() { kubectl --context kind-kinora "$@"; }
until kube get --raw /readyz >/dev/null 2>&1; do sleep 1; done
kube apply -f k8s/namespace.yaml

# The values go from .env to the cluster through a pipe, so they are never on the screen or in another file.
# The connection string is in the Secret too, as the course requirements ask.
kube create secret generic kinora-secrets --namespace kinora --dry-run=client -o yaml \
    --from-env-file=<(grep -E '^(DB_PASSWORD|ENCRYPTION_KEY)=.' .env; echo 'DB_URL=jdbc:postgresql://database:5432/garmin') \
    | kube apply --server-side -f -
echo "The cluster is ready."
