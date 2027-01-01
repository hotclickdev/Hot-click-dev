#!/usr/bin/env bash
# INF-02: vuelve a la imagen previa guardada por deploy.sh (o a la etiqueta indicada).
# Uso: scripts/lightsail/rollback.sh [etiqueta]   p.ej. rollback-AAAA-MM-DD o abc123
# Compose: suma /opt/hotclick/docker-compose.pgvector.yml si existe. Para otros archivos:
# COMPOSE_FILE=docker-compose.lightsail.yml:<ruta del adicional>
# Solo cambia la imagen que corre; no toca la base de datos ni el .env (no deshace migraciones).
set -euo pipefail

APP_DIR="${APP_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)}"
# Sin COMPOSE_FILE: el compose base más el adicional del servidor, si existe.
HC_COMPOSE_EXTRA="${HC_COMPOSE_EXTRA-/opt/hotclick/docker-compose.pgvector.yml}"
if [ -z "${COMPOSE_FILE:-}" ]; then
  COMPOSE_FILE=docker-compose.lightsail.yml
  if [ -f "$HC_COMPOSE_EXTRA" ]; then COMPOSE_FILE="$COMPOSE_FILE:$HC_COMPOSE_EXTRA"; fi
fi
SERVICE="${SERVICE:-app}"
IMAGE="${IMAGE:-hot_click_outlet-app}"
HEALTH_URL="${HEALTH_URL:-http://localhost:8080/api/health}"
HEALTH_DB_URL="${HEALTH_DB_URL:-$HEALTH_URL/db}"
HEALTH_TRIES="${HEALTH_TRIES:-30}"
HEALTH_SLEEP="${HEALTH_SLEEP:-5}"
STATE_DIR="${STATE_DIR:-$APP_DIR/.deploy}"

cd "$APP_DIR"
# COMPOSE_FILE admite varios archivos separados por ":" (base primero, luego los adicionales).
IFS=':' read -ra compose_files <<< "$COMPOSE_FILE"
compose=(docker compose)
for file in "${compose_files[@]}"; do
  compose+=(-f "$file")
done
if [ "$#" -ge 1 ]; then
  target="$IMAGE:$1"
else
  target="$(cat "$STATE_DIR/prev-image" 2>/dev/null || true)"
fi
if [ -z "$target" ]; then
  echo "ERROR: no hay imagen previa registrada; pasá la etiqueta como argumento." >&2
  exit 2
fi
if ! docker image inspect "$target" >/dev/null 2>&1; then
  echo "ERROR: no existe la imagen $target." >&2
  exit 2
fi

echo "Rollback a $target"
# Los errores posteriores se atribuyen en Sentry a la versión a la que se vuelve.
version="${target##*:}"
export SENTRY_RELEASE="${version##*-}" # el commit va al final: rollback-<fecha>-<hora>-<commit>
docker tag "$target" "$IMAGE:latest"
"${compose[@]}" up -d --no-deps --no-build "$SERVICE"

for _ in $(seq 1 "$HEALTH_TRIES"); do
  if curl -fsS -o /dev/null "$HEALTH_URL"; then
    db="$(curl -s -o /dev/null -w '%{http_code}' "$HEALTH_DB_URL" || true)"
    case "$db" in
      503 | 000) ;; # la base todavía no responde: se reintenta
      *)
        rm -f "$STATE_DIR/pendiente"
        echo "OK: rollback a $target sano"
        # Una imagen anterior puede no tener la ruta: no es un fallo del rollback.
        if [ "$db" != 200 ]; then
          echo "Aviso: $HEALTH_DB_URL devolvió $db; comprobá la base a mano." >&2
        fi
        exit 0
        ;;
    esac
  fi
  sleep "$HEALTH_SLEEP"
done
echo "ERROR: tras el rollback la app o la base siguen sin responder." >&2
exit 1
