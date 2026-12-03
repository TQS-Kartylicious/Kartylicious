#!/usr/bin/env bash
# Deploy Kartylicious production using an immutable GHCR image tag.

set -Eeuo pipefail

usage() {
  echo "Usage: bash deploy.sh <image-tag>" >&2
  exit 2
}

IMAGE_TAG="${1:-}"

if [[ -z "$IMAGE_TAG" ]]; then
  usage
fi

if [[ ! "$IMAGE_TAG" =~ ^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$ ]]; then
  echo "Invalid image tag: $IMAGE_TAG" >&2
  exit 2
fi

IMAGE_PREFIX="ghcr.io/tqs-kartylicious"
DEPLOY_PATH="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_FILE="docker-compose.prod.yml"
ENV_FILE=".env"
STATE_FILE=".last-good-image-tag"

cd "$DEPLOY_PATH"

for file in "$COMPOSE_FILE" "$ENV_FILE"; do
  if [[ ! -f "$file" ]]; then
    echo "Missing $file in $DEPLOY_PATH" >&2
    exit 1
  fi
done

compose() {
  sudo env IMAGE_TAG="$1" IMAGE_PREFIX="$IMAGE_PREFIX" \
    docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "${@:2}"
}

previous_tag=""
if [[ -s "$STATE_FILE" ]]; then
  previous_tag="$(tr -d '[:space:]' < "$STATE_FILE")"
else
  previous_tag="$(awk -F= '$1 == "IMAGE_TAG" {print $2; exit}' "$ENV_FILE")"
fi

echo "Validating production Compose configuration"
compose "$IMAGE_TAG" config --quiet

echo "Pulling production images: $IMAGE_TAG"
if ! compose "$IMAGE_TAG" pull; then
  echo "Image pull failed. Check GHCR authentication and image tag." >&2
  exit 1
fi

if compose "$IMAGE_TAG" up -d --remove-orphans --wait --wait-timeout 300; then
  printf '%s\n' "$IMAGE_TAG" > "$STATE_FILE"
  chmod 600 "$STATE_FILE"
  echo "Production deployment succeeded: $IMAGE_TAG"
  compose "$IMAGE_TAG" ps
  exit 0
fi

echo "Production deployment failed. Current status:" >&2
compose "$IMAGE_TAG" ps >&2 || true

if [[ -n "$previous_tag" && "$previous_tag" != "$IMAGE_TAG" ]]; then
  echo "Rolling back production to $previous_tag" >&2
  if compose "$previous_tag" pull &&
     compose "$previous_tag" up -d --remove-orphans --wait --wait-timeout 300; then
    echo "$previous_tag" > "$STATE_FILE"
    chmod 600 "$STATE_FILE"
    echo "Production rollback succeeded: $previous_tag" >&2
  else
    echo "Production rollback failed. Manual intervention required." >&2
  fi
else
  echo "No previous successful tag available for rollback." >&2
fi

exit 1
