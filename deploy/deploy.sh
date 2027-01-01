#!/usr/bin/env bash
# Updates this VM to a tested commit of main and restarts the backend.
#
# GitHub Actions (.github/workflows/deploy.yml) calls it over SSH with a key that authorized_keys
# restricts to this script, passing the commit CI tested. Run by hand with no argument, it takes
# the latest main. Output stays minimal because Actions logs are public: read app logs on the VM.
set -euo pipefail

COMPOSE_FILE=docker-compose.oracle-test.yml
HEALTH_TIMEOUT_SECONDS=300

# Wrapped in a function so bash has read the whole script before git replaces this file.
main() {
    cd "$(dirname "$(readlink -f "$0")")/.."

    exec 9>/tmp/sunju-deploy.lock
    flock 9

    # Under a restricted key, sshd puts what the client asked for here instead of running it.
    local commit="${SSH_ORIGINAL_COMMAND:-${1:-}}"
    if [[ -n "$commit" && ! "$commit" =~ ^[0-9a-f]{40}$ ]]; then
        echo "Refusing to deploy: expected a full commit id." >&2
        exit 2
    fi

    git fetch --quiet origin main
    commit="${commit:-$(git rev-parse origin/main)}"
    if ! git merge-base --is-ancestor "$commit" origin/main; then
        echo "Refusing to deploy: $commit is not on main." >&2
        exit 2
    fi

    local previous
    previous=$(git rev-parse HEAD)
    git checkout --quiet main
    git merge --quiet --ff-only "$commit"
    echo "Deploying $(git rev-parse --short HEAD)"

    docker compose -f "$COMPOSE_FILE" build --quiet
    if ! docker compose -f "$COMPOSE_FILE" up -d --wait --wait-timeout "$HEALTH_TIMEOUT_SECONDS"; then
        echo "The app did not become healthy. On the VM run: docker compose -f $COMPOSE_FILE logs --tail 200 app" >&2
        exit 1
    fi
    # The container health check only covers the app itself, so check the database and Redis once here.
    if ! docker compose -f "$COMPOSE_FILE" exec -T app \
        curl -fsS --max-time 20 --retry 3 --retry-all-errors -o /dev/null http://localhost:8080/actuator/health; then
        echo "The app started but cannot reach the database or Redis. On the VM run: docker compose -f $COMPOSE_FILE logs --tail 200 app" >&2
        exit 1
    fi
    # Compose does not notice edits inside a mounted file, so Caddy needs a restart to read its new config.
    if ! git diff --quiet "$previous" HEAD -- deploy/Caddyfile; then
        docker compose -f "$COMPOSE_FILE" restart caddy
    fi
    # Each build leaves the previous image untagged; without this the disk slowly fills up.
    docker image prune --force > /dev/null
    echo "Deployed and healthy"
}

main "$@"
exit
