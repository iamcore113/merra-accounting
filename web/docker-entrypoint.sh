#!/bin/sh
set -eu

if [ -z "${BACKEND_HEALTH_URL:-}" ]; then
  exit 0
fi

WAIT_TIMEOUT="${BACKEND_WAIT_TIMEOUT:-180}"
elapsed=0

check_backend() {
  old_ifs="$IFS"
  IFS=','
  for url in $BACKEND_HEALTH_URL; do
    url="$(echo "$url" | tr -d '[:space:]')"
    if [ -n "$url" ] && wget -qO- "$url" 2>/dev/null | grep -q '"UP"'; then
      IFS="$old_ifs"
      return 0
    fi
  done
  IFS="$old_ifs"
  return 1
}

echo "Waiting for backend to be ready (${BACKEND_HEALTH_URL})..."
until check_backend; do
  if [ "$elapsed" -ge "$WAIT_TIMEOUT" ]; then
    echo "Timed out after ${WAIT_TIMEOUT}s waiting for backend (${BACKEND_HEALTH_URL})" >&2
    exit 1
  fi
  sleep 2
  elapsed=$((elapsed + 2))
done

echo "Backend is healthy. Starting frontend server..."
