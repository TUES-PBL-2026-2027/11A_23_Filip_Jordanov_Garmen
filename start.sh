#!/usr/bin/env bash
# Starts the database and the app. Stop the app with Ctrl+C.
set -euo pipefail
cd "$(dirname "$0")"

# First run only: create the private .env file with a random database password.
if [ ! -f .env ]; then
    (umask 077 && printf 'DB_PASSWORD=%s\n\n# The app saves your Garmin API key here.\nGARMIN_API_KEY=\n' "$(openssl rand -hex 24)" > .env)
    echo "Created .env. Enter your Garmin API key on the page."
fi

docker compose up -d --wait
echo "Open http://localhost:8080 when the app has started."
exec ./mvnw -q spring-boot:run
