#!/usr/bin/env bash
# KARTY-274: pull an immutable image tag, update the production stack and roll
# back to the last successful tag when the new version does not become healthy.
#
# Run on the deployment server from the directory that contains .env and
# docker-compose.prod.yml:
#
#   bash deploy/remote-deploy.sh sha-<40-hex> ghcr.io/<owner> /opt/kartylicious
#
# The script never removes volumes and never runs destructive fixture scripts.

set -Eeuo pipefail

usage() {
  echo "Usage: $0 <image-tag> <image-prefix> [deploy-path]" >&2
  exit 2
}

IMAGE_TAG="${1:-}"
IMAGE_PREFIX="${2:-}"
DEPLOY_PATH="${3:-$(pwd)}"

if [[ -z "$IMAGE_TAG" || -z "$IMAGE_PREFIX" ]]; then
  usage
fi

if [[ ! "$IMAGE_TAG" =~ ^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$ ]]; then
  echo "Invalid image tag: $IMAGE_TAG" >&2
  exit 2
fi

if [[ ! "$IMAGE_PREFIX" =~ ^[a-z0-9.-]+(/[a-z0-9._-]+)*$ ]]; then
  echo "Invalid image prefix: $IMAGE_PREFIX" >&2
  exit 2
fi

COMPOSE_FILE="docker-compose.prod.yml"
ENV_FILE=".env"
STATE_FILE=".last-good-image-tag"

cd "$DEPLOY_PATH"

if [[ ! -f "$COMPOSE_FILE" ]]; then
  echo "Missing $COMPOSE_FILE in $DEPLOY_PATH" >&2
  exit 1
fi

if [[ ! -f "$ENV_FILE" ]]; then
  echo "Missing $ENV_FILE in $DEPLOY_PATH. Create it from .env.prod.example." >&2
  exit 1
fi

export IMAGE_TAG
export IMAGE_PREFIX

compose() {
  docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

echo "Validating the production Compose configuration"
compose config --quiet

previous_tag=""
if [[ -s "$STATE_FILE" ]]; then
  previous_tag="$(<"$STATE_FILE")"
  previous_tag="${previous_tag//[[:space:]]/}"
fi

echo "Pulling image tag $IMAGE_TAG"
if ! compose pull; then
  echo "Failed to pull images. Check that the server is logged in to GHCR and that the tag exists." >&2
  exit 1
fi

if compose up -d --remove-orphans --wait --wait-timeout 300; then
  printf '%s\n' "$IMAGE_TAG" > "$STATE_FILE"
  chmod 600 "$STATE_FILE" 2>/dev/null || true
  echo "Deployment succeeded: $IMAGE_TAG"
  compose ps
  exit 0
fi

echo "Deployment of $IMAGE_TAG failed. Current container status:" >&2
compose ps >&2 || true
echo "Container logs remain on the server: docker compose --env-file $ENV_FILE -f $COMPOSE_FILE logs" >&2

if [[ -n "$previous_tag" && "$previous_tag" != "$IMAGE_TAG" ]]; then
  echo "Rolling back to the previously deployed tag $previous_tag" >&2
  export IMAGE_TAG="$previous_tag"
  if compose pull && compose up -d --remove-orphans --wait --wait-timeout 300; then
    echo "Rollback succeeded: production is running $previous_tag" >&2
  else
    echo "Rollback failed. Manual intervention is required." >&2
  fi
else
  echo "No previous successful tag is recorded. Manual intervention is required." >&2
fi

exit 1
