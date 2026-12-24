#!/usr/bin/env bash
# Starts the database and the app. Stop the app with Ctrl+C.
set -euo pipefail
cd "$(dirname "$0")"

docker/create-env.sh
docker compose up -d --wait database
echo "Open http://localhost:8080 when the app has started."
exec ./mvnw -q spring-boot:run
