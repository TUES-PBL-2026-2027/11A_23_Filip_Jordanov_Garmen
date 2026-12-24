#!/usr/bin/env bash
# Runs the deploy step of the pipeline on this computer. Stop it with Ctrl+C.
# GitHub cannot reach the local cluster, but this runner asks GitHub for work and can.
set -euo pipefail
repository=TUES-PBL-2026-2027/11A_23_Filip_Jordanov_Garmen
folder=${KINORA_RUNNER:-$HOME/.local/share/kinora-runner}
version=2.339.1

if [ ! -x "$folder/run.sh" ]; then
    mkdir -p "$folder"
    archive=$folder/runner.tar.gz
    curl -fL -o "$archive" "https://github.com/actions/runner/releases/download/v$version/actions-runner-linux-x64-$version.tar.gz"
    echo "54f810059f43463d2caf9d57fec2fc04fab8f57fd207c6d77be57ff7f07ba11f  $archive" | sha256sum -c -
    tar -xzf "$archive" -C "$folder"
    rm "$archive"
fi
cd "$folder"
# GitHub removes a runner that did not connect for 14 days. Then it must register again.
if [ -f .runner ] && names=$(gh api "repos/$repository/actions/runners" --jq '.runners[].name') \
        && ! grep -qx kinora-local <<<"$names"; then
    echo "GitHub does not know this runner any more. Registering it again."
    rm -f .runner .credentials .credentials_rsaparams
fi
if [ ! -f .runner ]; then
    # The token works for one hour and only for this registration.
    token=$(gh api -X POST "repos/$repository/actions/runners/registration-token" --jq .token)
    ./config.sh --unattended --url "https://github.com/$repository" --token "$token" --name kinora-local --labels kinora
fi
exec ./run.sh
