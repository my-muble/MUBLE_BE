#!/usr/bin/env bash
set -euo pipefail

repository=${1:?GitHub repository required}
revision=${2:?Git commit required}
[[ "$repository" =~ ^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$ ]]
[[ "$revision" =~ ^[0-9a-f]{40}$ ]]

cd /home/ubuntu/muble-dev
exec 9>.deploy.lock
flock -w 120 9

compose=(docker compose)
is_current_revision() {
  local head
  head=$(git ls-remote --exit-code "https://github.com/$repository.git" refs/heads/dev)
  if [[ "${head%%$'\t'*}" != "$revision" ]]; then
    echo "Skipping $revision because dev has advanced."
    exit 0
  fi
}

is_current_revision
workdir=$(mktemp -d)
trap 'rm -rf "$workdir"' EXIT
mkdir "$workdir/source"
curl --fail --silent --show-error --location --retry 3 --max-time 120   "https://api.github.com/repos/$repository/tarball/$revision"   --output "$workdir/source.tar.gz"
tar -xzf "$workdir/source.tar.gz" --strip-components=1 -C "$workdir/source"

previous_container=$("${compose[@]}" ps -aq backend)
previous_image=$(docker inspect --format '{{.Image}}' "$previous_container")
backend_image=$(docker inspect --format '{{.Config.Image}}' "$previous_container")
candidate_image="muble-dev-candidate:$revision"
docker build --label "org.opencontainers.image.revision=$revision" --tag "$candidate_image" "$workdir/source"
is_current_revision

wait_for_backend() {
  local response
  for attempt in $(seq 1 40); do
    if response=$(curl -fsS --max-time 4 http://127.0.0.1:8080/actuator/health 2>/dev/null) &&
      grep -Eq '"status"[[:space:]]*:[[:space:]]*"UP"' <<< "$response"; then
      return 0
    fi
    sleep 3
  done
  return 1
}

docker tag "$candidate_image" "$backend_image"
docker image rm "$candidate_image" >/dev/null
if "${compose[@]}" up -d --no-deps --no-build --force-recreate backend && wait_for_backend; then
  echo "Deployed $revision"
  exit 0
fi

echo "Deployment failed. Restoring the previous backend image." >&2
docker tag "$previous_image" "$backend_image"
if "${compose[@]}" up -d --no-deps --no-build --force-recreate backend && wait_for_backend; then
  echo "Previous backend image is healthy." >&2
else
  echo "Previous backend image did not become healthy. Check the server and database migrations." >&2
fi
exit 1
