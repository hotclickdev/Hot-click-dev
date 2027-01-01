#!/usr/bin/env bash
# shellcheck disable=SC2015  # ok/ko nunca fallan
# Prueba de deploy.sh / rollback.sh con git, docker y curl falsos: no toca Docker, AWS ni red.
# Uso: bash scripts/lightsail/test-deploy-rollback.sh
set -euo pipefail
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
mkdir -p "$T/bin" "$T/app"
LOG="$T/calls.log"; export LOG T
echo "SECRETO_NO_IMPRIMIR=xyz" > "$T/app/.env"

cat > "$T/bin/git" <<'S'
#!/usr/bin/env bash
echo "git $*" >> "$LOG"
case "$1" in
  status) cat "$T/dirty" 2>/dev/null || true ;;
  rev-parse) if [ -f "$T/pulled" ]; then echo bbbbbbbbbbbb; else echo aaaaaaaaaaaa; fi ;;
  pull) touch "$T/pulled"; if [ -f "$T/selfchange" ]; then echo "# cambiado" >> "$T/copy/deploy.sh"; fi ;;
esac
S
cat > "$T/bin/docker" <<'S'
#!/usr/bin/env bash
echo "docker $*" >> "$LOG"
case "$*" in *" up -d "*) echo "release=${SENTRY_RELEASE:-}" >> "$LOG" ;; esac
if [ "$1 $2" = "image inspect" ]; then [ ! -f "$T/noimg" ]; fi
S
cat > "$T/bin/curl" <<'S'
#!/usr/bin/env bash
echo "curl $*" >> "$LOG"
[ -f "$T/unhealthy" ] && exit 22
url="${*: -1}"
case "$*" in
  *http_code*) if [ -f "$T/nodb" ]; then cat "$T/nodb"; else printf 200; fi ;;
  *) if [ "${url%/db}" != "$url" ] && [ -f "$T/nodb" ]; then exit 22; fi ;;
esac
S
cat > "$T/bin/sleep" <<'S'
#!/usr/bin/env bash
:
S
chmod +x "$T/bin/"*
export PATH="$T/bin:$PATH" APP_DIR="$T/app" HEALTH_TRIES=2 HC_COMPOSE_EXTRA="$T/no-existe.yml"
unset COMPOSE_FILE HC_DEPLOY_REANUDADO
fail=0; ok() { echo "ok - $1"; }; ko() { echo "FALLO - $1"; fail=1; }
reset() { rm -f "$LOG" "$T/pulled" "$T/dirty" "$T/noimg" "$T/unhealthy" "$T/nodb" "$T/selfchange"; rm -rf "$T/app/.deploy"; }

# 1) deploy feliz: backup antes del pull, imagen etiquetada con el commit nuevo
reset; out="$(bash "$DIR/deploy.sh" 2>&1)" && ok "deploy exit 0" || ko "deploy exit 0"
grep -Eq "docker tag hot_click_outlet-app:latest hot_click_outlet-app:rollback-[0-9]{4}-[0-9]{2}-[0-9]{2}-[0-9]{6}-aaaaaaaaaaaa$" "$LOG" && ok "tag de backup" || ko "tag de backup"
[ "$(grep -n 'docker tag .*:rollback-' "$LOG" | cut -d: -f1)" -lt "$(grep -n 'git pull' "$LOG" | cut -d: -f1)" ] && ok "backup antes del pull" || ko "backup antes del pull"
grep -q "git pull --ff-only origin master" "$LOG" && ok "pull ff-only" || ko "pull ff-only"
grep -q "compose -f docker-compose.lightsail.yml build --pull app" "$LOG" && ok "build con imagen base vigente" || ko "build con imagen base vigente"
grep -q "docker tag hot_click_outlet-app:latest hot_click_outlet-app:bbbbbbbbbbbb" "$LOG" && ok "imagen con commit" || ko "imagen con commit"
grep -q "compose -f docker-compose.lightsail.yml up -d --no-deps --no-build app" "$LOG" && ok "up servicio app" || ko "up servicio app"
[ "$(cat "$T/app/.deploy/prev-commit")" = aaaaaaaaaaaa ] && ok "prev-commit guardado" || ko "prev-commit guardado"
echo "$out" | grep -q SECRETO && ko "no imprime .env" || ok "no imprime .env"
grep -Eq "push|login" "$LOG" && ko "no publica imágenes" || ok "no publica imágenes"
grep -q "^release=bbbbbbbbbbbb$" "$LOG" && ok "versión para Sentry" || ko "versión para Sentry"

# 2) árbol sucio: no despliega
reset; echo " M x" > "$T/dirty"
if bash "$DIR/deploy.sh" >/dev/null 2>&1; then ko "sucio aborta"; else ok "sucio aborta"; fi
grep -q "git pull" "$LOG" && ko "sucio sin pull" || ok "sucio sin pull"

# 3) health falla: exit 1
reset; touch "$T/unhealthy"
if bash "$DIR/deploy.sh" >/dev/null 2>&1; then ko "health falla -> exit!=0"; else ok "health falla -> exit!=0"; fi

# 4) rollback usa la imagen previa guardada
reset; bash "$DIR/deploy.sh" >/dev/null 2>&1; : > "$LOG"
bash "$DIR/rollback.sh" >/dev/null 2>&1 && ok "rollback exit 0" || ko "rollback exit 0"
grep -Eq "docker tag hot_click_outlet-app:rollback-[0-9]{4}-[0-9]{2}-[0-9]{2}-[0-9]{6}-aaaaaaaaaaaa hot_click_outlet-app:latest" "$LOG" && ok "rollback retag" || ko "rollback retag"
grep -q "up -d --no-deps --no-build app" "$LOG" && ok "rollback sin build" || ko "rollback sin build"
grep -q "^release=aaaaaaaaaaaa$" "$LOG" && ok "versión tras rollback" || ko "versión tras rollback"

# 5) rollback sin estado ni argumento: error
reset
if bash "$DIR/rollback.sh" >/dev/null 2>&1; then ko "rollback sin estado"; else ok "rollback sin estado"; fi

# 6) compose adicionales: deploy y rollback pasan todos los archivos, en orden
reset
both="compose -f docker-compose.lightsail.yml -f /srv/extra.yml"
COMPOSE_FILE=docker-compose.lightsail.yml:/srv/extra.yml bash "$DIR/deploy.sh" >/dev/null 2>&1 || ko "deploy con adicional"
grep -q "$both build --pull app" "$LOG" && ok "build con adicional" || ko "build con adicional"
grep -q "$both up -d --no-deps --no-build app" "$LOG" && ok "up con adicional" || ko "up con adicional"
: > "$LOG"
COMPOSE_FILE=docker-compose.lightsail.yml:/srv/extra.yml bash "$DIR/rollback.sh" >/dev/null 2>&1 || ko "rollback con adicional"
grep -q "$both up -d --no-deps --no-build app" "$LOG" && ok "rollback con adicional" || ko "rollback con adicional"

# 7) el compose adicional del servidor se incluye solo cuando existe
reset; : > "$T/extra.yml"
HC_COMPOSE_EXTRA="$T/extra.yml" bash "$DIR/deploy.sh" >/dev/null 2>&1 || ko "deploy con adicional por defecto"
grep -qF -- "compose -f docker-compose.lightsail.yml -f $T/extra.yml up -d --no-deps --no-build app" "$LOG" && ok "adicional por defecto" || ko "adicional por defecto"

# 8) la base no responde: deploy y rollback fallan; una imagen sin la ruta (404) solo avisa
reset; echo 503 > "$T/nodb"
if bash "$DIR/deploy.sh" >/dev/null 2>&1; then ko "base caída -> deploy falla"; else ok "base caída -> deploy falla"; fi
if bash "$DIR/rollback.sh" >/dev/null 2>&1; then ko "base caída -> rollback falla"; else ok "base caída -> rollback falla"; fi
echo 404 > "$T/nodb"
bash "$DIR/rollback.sh" >/dev/null 2>&1 && ok "rollback a imagen sin /db" || ko "rollback a imagen sin /db"

# 9) repetir un despliegue fallido conserva el punto de retorno
reset; touch "$T/unhealthy"
bash "$DIR/deploy.sh" >/dev/null 2>&1 || true
first="$(cat "$T/app/.deploy/prev-image")"; : > "$LOG"
bash "$DIR/deploy.sh" >/dev/null 2>&1 || true
[ "$(cat "$T/app/.deploy/prev-image")" = "$first" ] && ok "retorno conservado" || ko "retorno conservado"
grep -q 'docker tag .*:rollback-' "$LOG" && ko "no etiqueta la imagen rota" || ok "no etiqueta la imagen rota"
rm -f "$T/unhealthy"
bash "$DIR/deploy.sh" >/dev/null 2>&1 || ko "deploy tras el fallo"
[ ! -f "$T/app/.deploy/pendiente" ] && ok "marca limpiada" || ko "marca limpiada"

# 10) si el pull cambia deploy.sh, sigue la versión nueva sin perder el commit previo
reset; mkdir -p "$T/copy"; cp "$DIR/deploy.sh" "$T/copy/deploy.sh"; touch "$T/selfchange"
bash "$T/copy/deploy.sh" >/dev/null 2>&1 && ok "relectura exit 0" || ko "relectura exit 0"
[ "$(grep -c 'git pull' "$LOG")" = 1 ] && ok "un solo pull" || ko "un solo pull"
[ "$(grep -c 'docker tag .*:rollback-' "$LOG")" = 1 ] && ok "un solo backup" || ko "un solo backup"
[ "$(cat "$T/app/.deploy/prev-commit")" = aaaaaaaaaaaa ] && ok "prev-commit tras relectura" || ko "prev-commit tras relectura"
grep -q "up -d --no-deps --no-build app" "$LOG" && ok "up tras relectura" || ko "up tras relectura"

exit $fail
