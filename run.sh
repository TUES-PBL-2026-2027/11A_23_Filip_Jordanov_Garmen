#!/usr/bin/env bash
# Runs the whole app in containers. The computer needs only Docker. Stop it with: docker compose down
set -euo pipefail
cd "$(dirname "$0")"

docker/create-env.sh
docker compose up --build --wait
echo "Kinora runs at http://localhost:${WEB_PORT:-8081}"
