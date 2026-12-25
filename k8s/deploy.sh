#!/usr/bin/env bash
# Installs one version in the cluster and waits until it works: k8s/deploy.sh <image tag>
# If the new version does not start, both parts go back to the old version.
set -euo pipefail
cd "$(dirname "$0")"
tag=${1:?Give the image tag, for example a commit}

kube() { kubectl --context kind-kinora --namespace kinora "$@"; }
image() { kube get deployment "$1" --ignore-not-found -o jsonpath='{.spec.template.spec.containers[0].image}'; }

old_backend=$(image backend)
old_frontend=$(image frontend)

go_back() {
    echo "The new version does not work. Going back to the old one."
    kube get pods
    kube logs deployment/backend --tail=40 || true
    # Undo only what this run changed. The first installation has no old version.
    if [ -n "$old_backend" ] && [ "$(image backend)" != "$old_backend" ]; then kube rollout undo deployment/backend; fi
    if [ -n "$old_frontend" ] && [ "$(image frontend)" != "$old_frontend" ]; then kube rollout undo deployment/frontend; fi
    exit 1
}

kubectl kustomize . | sed -E "s#(image: ghcr\.io/.*):latest#\1:$tag#" | kube apply -f -
kube rollout status statefulset/database --timeout=180s || go_back
kube rollout status deployment/backend --timeout=660s || go_back
kube rollout status deployment/frontend --timeout=660s || go_back
kube get pods -o wide
