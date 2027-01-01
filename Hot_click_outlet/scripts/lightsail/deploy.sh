#!/usr/bin/env bash
# INF-02: deploy en Lightsail con punto de retorno.
# Uso (en el servidor, desde cualquier carpeta):  scripts/lightsail/deploy.sh
# 1) guarda el commit actual y etiqueta la imagen actual como rollback-<fecha>-<hora UTC>-<commit>
# 2) git pull --ff-only, build de la imagen, la etiqueta con el commit nuevo
# 3) recrea solo la app (--no-deps: la base no se toca) y verifica /api/health y /api/health/db;
#    si falla, indica rollback.sh
# Si el pull cambia este mismo archivo, se vuelve a ejecutar con la versión nueva.
# ATENCIÓN: eso vale a partir de esta versión. El primer despliegue que la traiga todavía corre el
# script anterior: hacerlo a mano (docs/infra/recuperacion-desastres.md, «Primer despliegue»).
# Si el despliegue anterior no quedó sano, se conserva su punto de retorno (marca .deploy/pendiente).
# No respalda la base: el respaldo verificado va antes.
# Compose: suma /opt/hotclick/docker-compose.pgvector.yml si existe. Para otros archivos:
# COMPOSE_FILE=docker-compose.lightsail.yml:<ruta del adicional> scripts/lightsail/deploy.sh
# Nunca imprime .env. No publica imágenes en ningún registro.
set -euo pipefail

# Ruta absoluta, antes de cambiar de carpeta: se usa para releer el script tras el pull.
SELF="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/$(basename "${BASH_SOURCE[0]}")"
APP_DIR="${APP_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)}"
# Sin COMPOSE_FILE: el compose base más el adicional del servidor, si existe.
HC_COMPOSE_EXTRA="${HC_COMPOSE_EXTRA-/opt/hotclick/docker-compose.pgvector.yml}"
if [ -z "${COMPOSE_FILE:-}" ]; then
  COMPOSE_FILE=docker-compose.lightsail.yml
  if [ -f "$HC_COMPOSE_EXTRA" ]; then COMPOSE_FILE="$COMPOSE_FILE:$HC_COMPOSE_EXTRA"; fi
fi
SERVICE="${SERVICE:-app}"
IMAGE="${IMAGE:-hot_click_outlet-app}"
BRANCH="${BRANCH:-master}"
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

if [ "${HC_DEPLOY_REANUDADO:-}" = 1 ]; then
  # Segunda pasada tras el pull: el punto de retorno ya quedó guardado.
  prev="$(cat "$STATE_DIR/prev-commit")"
else
  if [ -n "$(git status --porcelain --untracked-files=no)" ]; then
    echo "ERROR: hay cambios locales sin commit; no se despliega." >&2
    exit 2
  fi

  mkdir -p "$STATE_DIR"
  kept="$(cat "$STATE_DIR/prev-image" 2>/dev/null || true)"
  if [ -f "$STATE_DIR/pendiente" ] && [ -n "$kept" ] && docker image inspect "$kept" >/dev/null 2>&1; then
    # La imagen latest puede ser la del intento fallido: no debe pasar a ser el punto de retorno.
    prev="$(cat "$STATE_DIR/prev-commit")"
    echo "Aviso: el despliegue anterior no quedó sano; se conserva el retorno a $kept"
  else
    prev="$(git rev-parse --short=12 HEAD)"
    echo "$prev" > "$STATE_DIR/prev-commit"
    if docker image inspect "$IMAGE:latest" >/dev/null 2>&1; then
      # Prefijo rollback-: es el que conservan el respaldo y la limpieza de disco.
      backup="$IMAGE:rollback-$(date -u +%Y-%m-%d-%H%M%S)-$prev"
      docker tag "$IMAGE:latest" "$backup"
      echo "$backup" > "$STATE_DIR/prev-image"
      echo "Backup: commit $prev, imagen $backup"
    else
      echo "Aviso: no existe $IMAGE:latest; no hay imagen previa para respaldar." >&2
      : > "$STATE_DIR/prev-image"
    fi
  fi

  self_antes="$(cksum < "$SELF")"
  git pull --ff-only origin "$BRANCH"
  if [ "$(cksum < "$SELF")" != "$self_antes" ]; then
    echo "deploy.sh cambió con el pull; se continúa con la versión nueva."
    HC_DEPLOY_REANUDADO=1 exec bash "$SELF" "$@"
  fi
fi
new="$(git rev-parse --short=12 HEAD)"
# Versión que Sentry muestra en cada error (el compose la pasa al contenedor).
export SENTRY_RELEASE="$new"
echo "Desplegando $prev -> $new"

: > "$STATE_DIR/pendiente"
# --pull: baja la imagen base vigente; sin él, la caché deja el JRE, Chromium y ffmpeg sin parches.
"${compose[@]}" build --pull "$SERVICE"
docker tag "$IMAGE:latest" "$IMAGE:$new"
"${compose[@]}" up -d --no-deps --no-build "$SERVICE"
echo "$new" > "$STATE_DIR/current-commit"

for _ in $(seq 1 "$HEALTH_TRIES"); do
  if curl -fsS -o /dev/null "$HEALTH_URL" && curl -fsS -o /dev/null "$HEALTH_DB_URL"; then
    rm -f "$STATE_DIR/pendiente"
    echo "OK: $IMAGE:$new sano en $HEALTH_URL y $HEALTH_DB_URL"
    exit 0
  fi
  sleep "$HEALTH_SLEEP"
done
echo "ERROR: /api/health o /api/health/db no respondió. Volver atrás con: scripts/lightsail/rollback.sh" >&2
exit 1
