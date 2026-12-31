#!/usr/bin/env bash

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_PROJECT="merra-accounting"
FRONTEND_PROJECT="merra-accounting-web"
BACKEND_COMPOSE="$ROOT_DIR/backend/compose.yaml"
FRONTEND_COMPOSE="$ROOT_DIR/web/compose.yaml"
BACKEND_ENV="$ROOT_DIR/backend/main/.env"
BACKEND_ENV_EXAMPLE="$ROOT_DIR/backend/.env.example"
FRONTEND_ENV="$ROOT_DIR/web/.env"
FRONTEND_ENV_EXAMPLE="$ROOT_DIR/web/.env.example"
SHARED_NETWORK="${BACKEND_PROJECT}_default"
FRONTEND_CONTAINER="merra-accounting-frontend"

usage() {
  cat <<EOF
Usage: $(basename "$0") [command]

Manage the full containerized Merra Accounting stack (PostgreSQL, Redis Stack,
SeaweedFS, Spring Boot backend, and Angular frontend).

Commands:
  up          Build and start all containers in order (default)
  down        Stop and remove containers and networks
  clean       Stop and remove containers, networks, and named volumes
  restart     Restart the full stack
  status|ps   Show status of all containers
  logs [svc]  Follow logs (optionally for a specific service)
  -h|--help   Show this help message
EOF
}

check_prerequisites() {
  if ! command -v docker >/dev/null 2>&1; then
    echo "Error: docker is not installed or not in PATH." >&2
    exit 1
  fi

  if ! docker compose version >/dev/null 2>&1; then
    echo "Error: 'docker compose' plugin is required." >&2
    exit 1
  fi

  if ! docker info >/dev/null 2>&1; then
    echo "Error: Docker daemon is not running or not accessible." >&2
    exit 1
  fi
}

ensure_env_files() {
  if [[ ! -f "$BACKEND_ENV" ]]; then
    if [[ -f "$BACKEND_ENV_EXAMPLE" ]]; then
      cp "$BACKEND_ENV_EXAMPLE" "$BACKEND_ENV"
      echo "Created $BACKEND_ENV from $BACKEND_ENV_EXAMPLE (review credentials before production use)."
    else
      echo "Error: $BACKEND_ENV not found." >&2
      exit 1
    fi
  fi

  if [[ ! -f "$FRONTEND_ENV" ]]; then
    if [[ -f "$FRONTEND_ENV_EXAMPLE" ]]; then
      cp "$FRONTEND_ENV_EXAMPLE" "$FRONTEND_ENV"
      echo "Created $FRONTEND_ENV from $FRONTEND_ENV_EXAMPLE."
    else
      echo "Error: $FRONTEND_ENV not found." >&2
      exit 1
    fi
  fi
}

backend_compose() {
  docker compose \
    -p "$BACKEND_PROJECT" \
    --env-file "$BACKEND_ENV" \
    -f "$BACKEND_COMPOSE" \
    "$@"
}

frontend_compose() {
  docker compose \
    -p "$FRONTEND_PROJECT" \
    --env-file "$FRONTEND_ENV" \
    -f "$FRONTEND_COMPOSE" \
    "$@"
}

start_stack() {
  ensure_env_files

  echo "=========================================="
  echo " Starting Merra Accounting (Containers)   "
  echo "=========================================="

  echo "[1/2] Starting external resources (PostgreSQL, Redis, SeaweedFS) and backend..."
  echo "      Backend will wait for db, redis, and seaweedfs healthchecks."
  backend_compose up -d --build --wait

  echo "[2/2] Backend is healthy. Starting frontend..."
  frontend_compose up --build --no-start
  docker network connect "$SHARED_NETWORK" "$FRONTEND_CONTAINER" >/dev/null 2>&1 || true
  frontend_compose up -d --no-recreate --wait

  # Load frontend port for display if configured in web/.env
  set -a
  # shellcheck disable=SC1090
  source "$FRONTEND_ENV"
  set +a

  echo "=========================================="
  echo " Merra Accounting is ready!               "
  echo "=========================================="
  echo " Frontend:        http://localhost:${FRONTEND_PORT:-4200}"
  echo " Backend API:     http://localhost:${BACKEND_PORT:-8080}"
  echo " Backend Health:  http://localhost:${BACKEND_PORT:-8080}/actuator/health"
  echo " Swagger UI:      http://localhost:${BACKEND_PORT:-8080}/swagger-ui.html"
  echo " Redis Insight:   http://localhost:8001"
  echo " SeaweedFS S3:    http://localhost:8333"
  echo " SeaweedFS Filer: http://localhost:8888"
}

stop_stack() {
  ensure_env_files
  frontend_compose down "$@"
  backend_compose down "$@"
}

main() {
  local cmd="${1:-up}"
  case "$cmd" in
    -h|--help|help)
      usage
      exit 0
      ;;
  esac

  check_prerequisites

  case "$cmd" in
    up)
      start_stack
      ;;
    down)
      stop_stack
      ;;
    clean)
      stop_stack -v
      ;;
    restart)
      stop_stack
      start_stack
      ;;
    status|ps)
      ensure_env_files
      backend_compose ps
      frontend_compose ps
      ;;
    logs)
      ensure_env_files
      shift || true
      if [[ "${1:-}" == "frontend" ]]; then
        frontend_compose logs -f "$@"
      else
        backend_compose logs -f "$@"
      fi
      ;;
    *)
      echo "Unknown command: $cmd" >&2
      usage
      exit 1
      ;;
  esac
}

main "$@"
