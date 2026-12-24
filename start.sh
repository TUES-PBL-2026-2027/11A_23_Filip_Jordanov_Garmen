#!/usr/bin/env bash
# Starts the database and the app. Stop the app with Ctrl+C.
set -euo pipefail
cd "$(dirname "$0")"

# First run only: create .env with a random database password.
if [ ! -f .env ]; then
    (umask 077 && echo "DB_PASSWORD=$(openssl rand -hex 24)" > .env)
    echo "Created .env with a random database password."
fi

docker compose up -d --wait
echo "Open http://localhost:8080 when the app has started."
exec ./mvnw -q spring-boot:run
