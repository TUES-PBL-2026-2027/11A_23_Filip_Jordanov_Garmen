#!/usr/bin/env bash
# Starts the database and the app. Stop the app with Ctrl+C.
set -euo pipefail
cd "$(dirname "$0")"

# First run only: create the private .env file with a random database password.
if [ ! -f .env ]; then
    (umask 077 && printf 'DB_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env)
    echo "Created .env. Create your account on the page."
fi

# The secret that encrypts the API keys in the database. Without it, saved keys cannot be read.
if ! grep -q '^ENCRYPTION_KEY=.' .env; then
    printf '\n# Encrypts the API keys in the database. Do not change or lose it.\nENCRYPTION_KEY=%s\n' "$(openssl rand -base64 32)" >> .env
fi

docker compose up -d --wait database
echo "Open http://localhost:8080 when the app has started."
exec ./mvnw -q spring-boot:run
