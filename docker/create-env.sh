#!/usr/bin/env bash
# Creates the private .env file with random secrets. It never changes values that exist.
set -euo pipefail
cd "$(dirname "$0")/.."

random() { head -c "$1" /dev/urandom; }

# First run only: create the private .env file with a random database password.
if [ ! -f .env ]; then
    (umask 077 && printf 'DB_PASSWORD=%s\n' "$(random 24 | od -An -tx1 | tr -d ' \n')" > .env)
    echo "Created .env. Create your account on the page."
fi

# The secret that encrypts the API keys in the database. Without it, saved keys cannot be read.
if ! grep -q '^ENCRYPTION_KEY=.' .env; then
    printf '\n# Encrypts the API keys in the database. Do not change or lose it.\nENCRYPTION_KEY=%s\n' "$(random 32 | base64 | tr -d '\n')" >> .env
fi
