#!/usr/bin/env bash
# ============================================================
# HOTCLICK — Respaldo por capas a Google Drive (cifrado antes de salir)
# ============================================================
# Corre en el SERVIDOR de producción, por cron. No se instala solo:
# ver docs/infra/respaldo-drive.md.
#
# Capas (subcomando):
#   bd        Postgres: pg_dump -Fc -> verificación (pg_restore --list) -> age -> Drive.
#             Rotación 7 diarios / 4 semanales / 3 mensuales. Manifiesto cifrado
#             con conteos de tablas clave y versión de Flyway (sin datos personales).
#   config    Configuración del servidor SIN secretos (compose, nginx, cron, units)
#             + inventario de NOMBRES de variables del .env (nunca valores) -> age.
#   archivos  Buckets de imágenes y archivos privados (S3/OCI) -> rclone crypt,
#             incremental (sync con --backup-dir fechado; nada se pierde al borrar).
#   secretos  .env y otros secretos -> age con una llave DISTINTA (la del dueño).
#             Solo sube si cambiaron.
#   codigo    git bundle del clon del servidor (+ imagen rollback-* opcional) -> age.
#   nocturno  bd + config + archivos     (cron diario)
#   semanal   codigo + secretos          (cron semanal)
#
# Seguridad:
#   - El servidor solo tiene llaves PÚBLICAS de age: no puede descifrar respaldos viejos.
#   - El dump en claro nunca se escribe a disco (tubería pg_dump | age).
#   - El registro solo lleva fechas, capa, nombre de archivo, bytes y conteo de
#     entradas del TOC. Nada de filas, correos, nombres, URLs con token ni claves.
#   - Nunca usar `bash -x` con este script: imprimiría variables.
#
# Configuración: /etc/hotclick/respaldo-drive.env (600, root). Plantilla en
# scripts/backup/respaldo-drive.env.example. Las claves las pone el dueño.
set -euo pipefail
umask 077

ENV_FILE="${RESPALDO_ENV_FILE:-/etc/hotclick/respaldo-drive.env}"
if [[ -r "$ENV_FILE" ]]; then
  # Solo se carga si es del usuario que corre el script (root en el servidor) y nadie más
  # puede leerlo ni escribirlo (600 o 400).
  _perm="$(stat -c '%u %a' "$ENV_FILE")"
  [[ "$_perm" == "$(id -u) 600" || "$_perm" == "$(id -u) 400" ]] \
    || { echo "respaldo: ERROR: $ENV_FILE debe ser del usuario que corre el respaldo y tener permisos 600" >&2; exit 1; }
  set -a
  # shellcheck disable=SC1090
  . "$ENV_FILE"
  set +a
fi

# ---------- Variables (todas sobreescribibles desde el .env) ----------
export RCLONE_CONFIG="${RCLONE_CONFIG:-/etc/hotclick/rclone.conf}"
REMOTO="${RESPALDO_REMOTO:-hcdrive:hotclick-respaldos}"          # Drive, carpeta dedicada
REMOTO_CIFRADO="${RESPALDO_REMOTO_CIFRADO:-hccifrado:}"           # crypt encima de $REMOTO/archivos-cifrados
AGE_R="${RESPALDO_AGE_RECIPIENT:-}"                               # age1... (pública, respaldos)
AGE_R_SECRETOS="${RESPALDO_AGE_RECIPIENT_SECRETOS:-}"             # age1... (pública, OTRA llave)
DIR_LOCAL="${RESPALDO_DIR_LOCAL:-/var/backups/hotclick-drive}"
LOG="${RESPALDO_LOG:-/var/log/hotclick-respaldo-drive.log}"
LOCAL_KEEP="${RESPALDO_LOCAL_KEEP:-2}"
DIARIOS="${RESPALDO_DIARIOS:-7}"
SEMANALES="${RESPALDO_SEMANALES:-4}"
MENSUALES="${RESPALDO_MENSUALES:-3}"
MIN_BYTES="${RESPALDO_MIN_BYTES:-10240}"
PG_CONTENEDOR="${RESPALDO_PG_CONTENEDOR:-hotclick-postgres}"
# Comandos inyectables (pruebas). Por defecto usan el usuario y la base del propio contenedor
# ($POSTGRES_USER y $POSTGRES_DB se expanden DENTRO del contenedor, a propósito).
# shellcheck disable=SC2016
PG_DUMP_CMD="${RESPALDO_PG_DUMP_CMD:-docker exec $PG_CONTENEDOR sh -c 'pg_dump -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -Fc'}"
PG_LIST_CMD="${RESPALDO_PG_LIST_CMD:-docker exec -i $PG_CONTENEDOR pg_restore --list}"
# shellcheck disable=SC2016
PSQL_CMD="${RESPALDO_PSQL_CMD:-docker exec -i $PG_CONTENEDOR sh -c 'psql -X -q -A -t -v ON_ERROR_STOP=1 -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\"'}"
TABLAS_CLAVE="${RESPALDO_TABLAS_CLAVE:-hot_click_usuario_tb hot_click_empresa_tb hot_click_producto_tb hot_click_pedido_tb hot_click_pedido_item_tb hot_click_pago_tb hot_click_comprobante_fiscal_tb flyway_schema_history}"
ARCHIVOS_ORIGENES="${RESPALDO_ARCHIVOS_ORIGENES:-}"               # "hcs3:bucket-publico hcs3:bucket-privado"
ARCHIVOS_VERSIONES_DIAS="${RESPALDO_ARCHIVOS_VERSIONES_DIAS:-90}"
ARCHIVOS_MAX_BORRADOS="${RESPALDO_ARCHIVOS_MAX_BORRADOS:-500}"    # tope de borrados por corrida y bucket
CONFIG_RUTAS="${RESPALDO_CONFIG_RUTAS:-/opt/hotclick/docker-compose.pgvector.yml /opt/hotclick/app/Hot_click_outlet/docker-compose.lightsail.yml /opt/hotclick/bin /etc/nginx /etc/cron.d /etc/systemd/system}"
ENV_APP="${RESPALDO_ENV_APP:-/opt/hotclick/app/Hot_click_outlet/.env}"
SECRETOS_RUTAS="${RESPALDO_SECRETOS_RUTAS:-$ENV_APP}"
SECRETOS_KEEP="${RESPALDO_SECRETOS_KEEP:-8}"
CODIGO_REPO="${RESPALDO_CODIGO_REPO:-/opt/hotclick/app}"
CODIGO_KEEP="${RESPALDO_CODIGO_KEEP:-4}"
CODIGO_IMAGEN="${RESPALDO_CODIGO_IMAGEN:-0}"                      # 1 = también la última imagen rollback-*
IMAGEN_REPO="${RESPALDO_IMAGEN_REPO:-hot_click_outlet-app}"
IMAGEN_KEEP="${RESPALDO_IMAGEN_KEEP:-2}"
HEARTBEAT="${RESPALDO_HEARTBEAT_URL:-}"                           # healthchecks.io (nocturno)
HEARTBEAT_SEMANAL="${RESPALDO_HEARTBEAT_URL_SEMANAL:-}"           # healthchecks.io (semanal)
RCLONE_FLAGS=(--retries 5 --low-level-retries 10 --stats 0)
if [[ -n "${RESPALDO_RCLONE_FLAGS_EXTRA:-}" ]]; then
  read -ra _extra <<<"$RESPALDO_RCLONE_FLAGS_EXTRA"; RCLONE_FLAGS+=("${_extra[@]}")
fi

AHORA_UTC="$(date -u +%Y%m%dT%H%M%SZ)"
HOY="$(date -u +%Y-%m-%d)"
TMP=""
PARCIALES=()
CMD=""
HB=""
BD_SUBIDA=0   # 1 = la copia de la base de esta corrida ya quedó subida y verificada

# ---------- Utilidades ----------
log()  { printf '%s %s\n' "$(date -u +%FT%TZ)" "$*" | tee -a "$LOG" >&2; }
die()  { log "ERROR $*"; exit 1; }

# Marca de hora que lee el panel de seguridad (solo la fecha, sin datos). Nunca hace fallar el respaldo.
marcar() {  # $1 = respaldo-ok | respaldo-fallo
  local dir="${RESPALDO_ESTADO_DIR:-/var/lib/hotclick-estado}"
  { mkdir -p "$dir" && date -u +%FT%TZ >"$dir/$1" && chmod 755 "$dir" && chmod 644 "$dir/$1"; } 2>/dev/null \
    || log "aviso: no se pudo dejar la marca $1"
}

limpiar() {
  local f
  for f in "${PARCIALES[@]:-}"; do [[ -n "$f" && -e "$f" ]] && rm -f -- "$f"; done
  if [[ -n "$TMP" && -d "$TMP" && -f "$TMP/.respaldo-drive-tmp" ]]; then rm -r -- "$TMP"; fi
  return 0
}
trap limpiar EXIT

alertar() {  # Telegram opcional; nunca imprime el token.
  local msg="$1"
  [[ -n "${TELEGRAM_BOT_TOKEN:-}" && -n "${TELEGRAM_CHAT_ID:-}" ]] || return 0
  # La URL (con el token) va por stdin con -K -, no como argumento: así no aparece en `ps`.
  printf 'url = "https://api.telegram.org/bot%s/sendMessage"\n' "$TELEGRAM_BOT_TOKEN" \
    | curl -fsS -m 15 -o /dev/null -K - \
      --data-urlencode "chat_id=${TELEGRAM_CHAT_ID}" --data-urlencode "text=${msg}" 2>/dev/null || true
}

latido() {  # $1 = url base, $2 = "" | "/start" | "/fail". Nunca se registra la URL.
  [[ -n "$1" ]] || return 0
  printf 'url = "%s%s"\n' "$1" "$2" | curl -fsS -m 10 --retry 3 -o /dev/null -K - 2>/dev/null \
    || log "aviso: no se pudo enviar el latido${2}"
}

requiere() { local c; for c in "$@"; do command -v "$c" >/dev/null || die "falta el comando '$c'"; done; }

validar_recipient() {  # $1 nombre, $2 valor
  [[ "$2" =~ ^age1[0-9a-z]{58}$ ]] || die "$1 debe ser una llave pública age (age1...); nunca la privada"
}

preparar() {
  requiere age rclone curl sha256sum md5sum tar gzip
  validar_recipient RESPALDO_AGE_RECIPIENT "$AGE_R"
  [[ "$LOCAL_KEEP" =~ ^[1-9][0-9]*$ && "$DIARIOS" =~ ^[1-9][0-9]*$ && "$SEMANALES" =~ ^[0-9]+$ && "$MENSUALES" =~ ^[0-9]+$ ]] \
    || die "las cantidades de rotación deben ser enteros"
  # Con 0 se borraría hasta la copia recién subida.
  [[ "$SECRETOS_KEEP" =~ ^[1-9][0-9]*$ && "$CODIGO_KEEP" =~ ^[1-9][0-9]*$ && "$IMAGEN_KEEP" =~ ^[1-9][0-9]*$ ]] \
    || die "RESPALDO_SECRETOS_KEEP, RESPALDO_CODIGO_KEEP y RESPALDO_IMAGEN_KEEP deben ser 1 o más"
  [[ "$ARCHIVOS_MAX_BORRADOS" =~ ^[0-9]+$ ]] || die "RESPALDO_ARCHIVOS_MAX_BORRADOS debe ser un entero"
  [[ -r "$RCLONE_CONFIG" ]] || die "no se puede leer RCLONE_CONFIG (lo crea el dueño, ver docs/infra/respaldo-drive.md)"
  mkdir -p "$DIR_LOCAL"; chmod 700 "$DIR_LOCAL"
  TMP="$(mktemp -d)"; chmod 700 "$TMP"; : >"$TMP/.respaldo-drive-tmp"
}

espacio_libre_mb() { df -Pm "$1" | awk 'NR==2 {print $4}'; }

es_age() { [[ "$(head -c 21 "$1" 2>/dev/null)" == "age-encryption.org/v1" ]]; }

# Sube un archivo y comprueba el MD5 que reporta Drive contra el local.
subir() {  # $1 local, $2 carpeta remota
  local f="$1" dest="$2" nombre local_md5 remoto_md5
  nombre="$(basename "$f")"
  rclone copyto "${RCLONE_FLAGS[@]}" "$f" "$dest/$nombre"
  local_md5="$(md5sum "$f" | awk '{print $1}')"
  remoto_md5="$(rclone md5sum "$dest/$nombre" 2>/dev/null | awk '{print $1}')"
  if [[ -n "$remoto_md5" ]]; then
    [[ "$local_md5" == "$remoto_md5" ]] || die "MD5 remoto distinto para $nombre: subida corrupta"
  else
    # Destinos sin MD5 (p. ej. crypt): al menos el tamaño.
    [[ "$(rclone size --json "$dest/$nombre" | grep -o '"bytes":[0-9]*' | cut -d: -f2)" == "$(stat -c %s "$f")" ]] \
      || die "tamaño remoto distinto para $nombre"
  fi
}

# Sellos de tiempo (AAAAMMDDTHHMMSSZ) presentes en una carpeta remota, ordenados.
sellos_remotos() { { rclone lsf --files-only "$1" 2>/dev/null || true; } | grep -oE '[0-9]{8}T[0-9]{6}Z' | sort -u || true; }

# Conserva los N juegos más recientes de una carpeta (juego = mismo sello de tiempo).
rotar_remoto() {  # $1 carpeta remota, $2 N
  local dir="$1" n="$2" sellos s
  [[ "$n" =~ ^[0-9]+$ ]] || return 0
  mapfile -t sellos < <(sellos_remotos "$dir")
  (( ${#sellos[@]} > n )) || return 0
  for s in "${sellos[@]:0:${#sellos[@]}-n}"; do
    rclone delete "${RCLONE_FLAGS[@]}" "$dir" --include "*${s}*" --max-depth 1
    log "rotación: borrado juego $s de $(basename "$dir")"
  done
}

ultimo_sello() { sellos_remotos "$1" | tail -1; }

copiar_juego() {  # $1 origen, $2 destino, $3 sello
  local f
  while read -r f; do
    [[ -n "$f" ]] && rclone copyto "${RCLONE_FLAGS[@]}" "$1/$f" "$2/$f"
  done < <({ rclone lsf --files-only "$1" || true; } | grep -F "$3" || true)
}

# Promueve el juego de hoy a semanal (si el último semanal tiene 7 días o más)
# y a mensual (si no hay uno de este mes). No depende de que corra un día fijo.
promover() {  # $1 base remota de la capa (…/bd), $2 sello
  local base="$1" sello="$2" ult dias
  ult="$(ultimo_sello "$base/semanal")"
  dias=9999
  if [[ -n "$ult" ]]; then
    dias=$(( ( $(date -u -d "${sello:0:8}" +%s) - $(date -u -d "${ult:0:8}" +%s) ) / 86400 ))
  fi
  if (( SEMANALES > 0 && dias >= 7 )); then
    copiar_juego "$base/diario" "$base/semanal" "$sello"
    log "promovido $sello a semanal"
    rotar_remoto "$base/semanal" "$SEMANALES"
  fi
  ult="$(ultimo_sello "$base/mensual")"
  if (( MENSUALES > 0 )) && [[ "${ult:0:6}" != "${sello:0:6}" ]]; then
    copiar_juego "$base/diario" "$base/mensual" "$sello"
    log "promovido $sello a mensual"
    rotar_remoto "$base/mensual" "$MENSUALES"
  fi
}

rotar_local() {  # $1 patrón (glob) , $2 N
  local -a todos; local f
  mapfile -t todos < <(compgen -G "$DIR_LOCAL/$1" | sort || true)
  (( ${#todos[@]} > $2 )) || return 0
  for f in "${todos[@]:0:${#todos[@]}-$2}"; do rm -f -- "$f"; done
}

consulta() { echo "$1" | bash -c "$PSQL_CMD" | tr -d '[:space:]'; }

# ---------- Capa 1: base de datos ----------
capa_bd() {
  local stem="hotclick-bd-$AHORA_UTC" final parcial toc manif entradas t c primero=1 bytes f
  local -a falt=()
  final="$DIR_LOCAL/$stem.dump.age"; parcial="$final.partial"; PARCIALES+=("$parcial")
  toc="$TMP/toc.txt"; manif="$TMP/manifiesto.json"
  (( $(espacio_libre_mb "$DIR_LOCAL") > ${RESPALDO_MIN_LIBRE_MB:-1024} )) || die "bd: poco espacio libre en el disco local"

  # Manifiesto (antes del dump): solo conteos y versión. Sin filas.
  {
    printf '{"sello":"%s","tablas":{' "$AHORA_UTC"
    for t in $TABLAS_CLAVE; do
      [[ "$t" =~ ^[a-z_][a-z0-9_]*$ ]] || die "nombre de tabla inválido en RESPALDO_TABLAS_CLAVE"
      c="$(consulta "SELECT CASE WHEN to_regclass('public.$t') IS NULL THEN -1 ELSE (SELECT count(*) FROM public.$t) END;")"
      (( primero )) || printf ','; primero=0
      printf '"%s":%s' "$t" "${c:--1}"
    done
    printf '},"flyway_version":"%s"' "$(consulta "SELECT coalesce(max(version::int)::text,'') FROM public.flyway_schema_history WHERE success AND version ~ '^[0-9]+\$';")"
    printf ',"flyway_fallidas":%s' "$(consulta "SELECT count(*) FROM public.flyway_schema_history WHERE NOT success;")"
    printf ',"postgres":"%s"}\n' "$(consulta "SHOW server_version_num;")"
  } >"$manif" || die "bd: no se pudo armar el manifiesto"

  # Dump en tubería: una copia va a pg_restore --list (verificación) y otra a age.
  # pg_restore drena la entrada para que tee no reciba SIGPIPE.
  if ! bash -c "$PG_DUMP_CMD" \
      | tee >(bash -c "$PG_LIST_CMD" >"$toc" 2>/dev/null; echo $? >"$TMP/rc_list"; cat >/dev/null) \
      | age -r "$AGE_R" -o "$parcial"; then
    die "bd: falló pg_dump o el cifrado; no se guardó nada"
  fi
  for _ in $(seq 1 50); do [[ -s "$TMP/rc_list" ]] && break; sleep 0.2; done
  [[ "$(cat "$TMP/rc_list" 2>/dev/null)" == "0" ]] || die "bd: pg_restore --list falló: dump inválido"
  entradas="$(grep -cv '^;' "$toc" || true)"
  (( entradas > 0 )) || die "bd: el TOC del dump está vacío"
  for t in flyway_schema_history hot_click_pedido_tb hot_click_usuario_tb; do
    grep -qE "TABLE( DATA)? public $t " "$toc" || falt+=("$t")
  done
  (( ${#falt[@]} == 0 )) || die "bd: faltan tablas en el dump: ${falt[*]}"
  bytes="$(stat -c %s "$parcial")"
  (( bytes >= MIN_BYTES )) || die "bd: respaldo sospechosamente chico ($bytes bytes)"
  es_age "$parcial" || die "bd: el archivo no quedó cifrado con age"
  mv -- "$parcial" "$final"
  age -r "$AGE_R" -o "$DIR_LOCAL/$stem.manifest.json.age" "$manif"
  ( cd "$DIR_LOCAL" && sha256sum "$stem.dump.age" "$stem.manifest.json.age" >"$stem.sha256" )
  log "bd: dump OK $stem.dump.age ($bytes bytes, $entradas entradas TOC)"

  for f in "$final" "$DIR_LOCAL/$stem.manifest.json.age" "$DIR_LOCAL/$stem.sha256"; do subir "$f" "$REMOTO/bd/diario"; done
  log "bd: subido a Drive y MD5 verificado"
  marcar respaldo-ok
  BD_SUBIDA=1
  rotar_remoto "$REMOTO/bd/diario" "$DIARIOS"
  promover "$REMOTO/bd" "$AHORA_UTC"
  rotar_local 'hotclick-bd-*.dump.age' "$LOCAL_KEEP"
  rotar_local 'hotclick-bd-*.manifest.json.age' "$LOCAL_KEEP"
  rotar_local 'hotclick-bd-*.sha256' "$LOCAL_KEEP"
}

# ---------- Capa 3: configuración sin secretos ----------
capa_config() {
  local stem="hotclick-config-$AHORA_UTC" dir out r
  local -a existentes=()
  dir="$TMP/config"; mkdir -p "$dir"
  # Inventario de NOMBRES de variables (nunca valores).
  if [[ -r "$ENV_APP" ]]; then
    { grep -oE '^[[:space:]]*(export[[:space:]]+)?[A-Za-z_][A-Za-z0-9_]*=' "$ENV_APP" || true; } \
      | sed -E 's/^[[:space:]]*(export[[:space:]]+)?//; s/=$//' | sort -u >"$dir/variables-env-NOMBRES.txt"
  fi
  { crontab -l 2>/dev/null || true; } >"$dir/crontab-root.txt"
  { command -v docker >/dev/null && docker ps -a --format '{{.Names}}\t{{.Image}}\t{{.Status}}' || true; } >"$dir/docker-ps.txt"
  { command -v docker >/dev/null && docker images --format '{{.Repository}}:{{.Tag}}\t{{.ID}}\t{{.CreatedSince}}' || true; } >"$dir/docker-images.txt"
  { uname -srm; grep -E '^(NAME|VERSION)=' /etc/os-release 2>/dev/null; command -v docker >/dev/null && docker --version; rclone version 2>/dev/null | head -1; age --version 2>/dev/null; } >"$dir/versiones.txt" || true
  for r in $CONFIG_RUTAS; do [[ -e "$r" ]] && existentes+=("$r"); done
  out="$DIR_LOCAL/$stem.tar.gz.age"; PARCIALES+=("$out.partial")
  # Excluye cualquier cosa con pinta de secreto.
  tar -czf - --ignore-failed-read \
      --exclude='.env' --exclude='.env.*' --exclude='*.key' --exclude='*.pem' --exclude='*.p12' \
      --exclude='*.pfx' --exclude='*.htpasswd' --exclude='rclone.conf' --exclude='*secret*' --exclude='*token*' \
      --exclude='respaldo-drive.env' \
      -C "$TMP" config "${existentes[@]}" 2>/dev/null \
    | age -r "$AGE_R" -o "$out.partial" || die "config: falló el empaquetado"
  es_age "$out.partial" || die "config: no quedó cifrado"
  mv -- "$out.partial" "$out"
  ( cd "$DIR_LOCAL" && sha256sum "$(basename "$out")" >"$stem.sha256" )
  subir "$out" "$REMOTO/config/diario"; subir "$DIR_LOCAL/$stem.sha256" "$REMOTO/config/diario"
  log "config: OK $(basename "$out") ($(stat -c %s "$out") bytes, ${#existentes[@]} rutas)"
  rotar_remoto "$REMOTO/config/diario" "$DIARIOS"
  promover "$REMOTO/config" "$AHORA_UTC"
  rotar_local 'hotclick-config-*' "$(( LOCAL_KEEP * 2 ))"
}

# ---------- Capa 2: archivos (buckets) ----------
capa_archivos() {
  local origen nombre d viejo
  if [[ -z "$ARCHIVOS_ORIGENES" ]]; then log "archivos: RESPALDO_ARCHIVOS_ORIGENES vacío; se omite"; return 0; fi
  [[ "$ARCHIVOS_VERSIONES_DIAS" =~ ^[1-9][0-9]*$ ]] || die "RESPALDO_ARCHIVOS_VERSIONES_DIAS inválido"
  for origen in $ARCHIVOS_ORIGENES; do
    nombre="$(echo "${origen#*:}" | tr '/:' '__')"
    [[ "$nombre" =~ ^[A-Za-z0-9._-]+$ ]] || die "archivos: origen con nombre raro"
    # sync con --backup-dir: lo borrado o reemplazado en el origen se MUEVE a versiones/<fecha>, no se pierde.
    # --max-delete: si el origen aparece vacío o casi (remoto mal configurado, bucket
    # equivocado), se detiene en vez de mover todo a versiones; falla y avisa.
    rclone sync "${RCLONE_FLAGS[@]}" --fast-list --transfers 4 --checkers 8 \
      --max-delete "$ARCHIVOS_MAX_BORRADOS" \
      "$origen" "${REMOTO_CIFRADO}actual/$nombre" \
      --backup-dir "${REMOTO_CIFRADO}versiones/$HOY/$nombre" \
      || die "archivos: falló la copia de $nombre (o superó $ARCHIVOS_MAX_BORRADOS borrados: revisar el origen; para un borrado masivo legítimo, subir RESPALDO_ARCHIVOS_MAX_BORRADOS una vez)"
    log "archivos: $nombre sincronizado ($(rclone size --json "${REMOTO_CIFRADO}actual/$nombre" 2>/dev/null | grep -o '"count":[0-9]*' | cut -d: -f2) objetos)"
  done
  # Retención de versiones por fecha de carpeta (no por fecha del archivo).
  viejo="$(date -u -d "-$ARCHIVOS_VERSIONES_DIAS days" +%Y-%m-%d)"
  while read -r d; do
    d="${d%/}"
    [[ "$d" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] || continue
    if [[ "$d" < "$viejo" ]]; then rclone purge "${RCLONE_FLAGS[@]}" "${REMOTO_CIFRADO}versiones/$d"; log "archivos: versiones $d purgadas"; fi
  done < <(rclone lsf --dirs-only "${REMOTO_CIFRADO}versiones" 2>/dev/null || true)
}

# ---------- Capa 4: secretos (llave distinta) ----------
capa_secretos() {
  local stem="hotclick-secretos-$AHORA_UTC" out huella estado r
  local -a existentes=()
  estado="$DIR_LOCAL/.secretos-huella"
  validar_recipient RESPALDO_AGE_RECIPIENT_SECRETOS "$AGE_R_SECRETOS"
  [[ "$AGE_R_SECRETOS" != "$AGE_R" ]] || die "secretos: la llave de secretos debe ser DISTINTA de la de respaldos"
  for r in $SECRETOS_RUTAS; do [[ -e "$r" ]] && existentes+=("$r"); done
  (( ${#existentes[@]} > 0 )) || { log "secretos: ninguna ruta existe; se omite"; return 0; }
  huella="$(find "${existentes[@]}" -type f -print0 | sort -z | xargs -0 sha256sum | sha256sum | awk '{print $1}')"
  if [[ -f "$estado" && "$(cat "$estado")" == "$huella" && "${RESPALDO_SECRETOS_FORZAR:-0}" != "1" ]]; then
    log "secretos: sin cambios desde la última copia; no se sube"; return 0
  fi
  out="$TMP/$stem.tar.gz.age"
  tar -czf - "${existentes[@]}" 2>/dev/null | age -r "$AGE_R_SECRETOS" -o "$out" || die "secretos: falló el cifrado"
  es_age "$out" || die "secretos: no quedó cifrado"
  subir "$out" "$REMOTO/secretos"
  echo "$huella" >"$estado"
  log "secretos: OK $(basename "$out") (${#existentes[@]} rutas)"
  rotar_remoto "$REMOTO/secretos" "$SECRETOS_KEEP"
}

# ---------- Capa 5: código ----------
capa_codigo() {
  local stem="hotclick-codigo-$AHORA_UTC" bundle out tag
  bundle="$TMP/$stem.bundle"
  requiere git
  [[ -d "$CODIGO_REPO/.git" ]] || die "codigo: $CODIGO_REPO no es un repo git"
  git -C "$CODIGO_REPO" bundle create "$bundle" --all 2>/dev/null || die "codigo: no se pudo crear el bundle"
  git -C "$CODIGO_REPO" bundle verify "$bundle" >/dev/null 2>&1 || die "codigo: el bundle no verifica"
  out="$TMP/$stem.bundle.age"
  age -r "$AGE_R" -o "$out" "$bundle"
  subir "$out" "$REMOTO/codigo"
  log "codigo: OK $(basename "$out") ($(stat -c %s "$out") bytes)"
  rotar_remoto "$REMOTO/codigo" "$CODIGO_KEEP"
  if [[ "$CODIGO_IMAGEN" == "1" ]]; then
    requiere docker
    tag="$(docker images --format '{{.Tag}}' "$IMAGEN_REPO" | grep -E '^rollback-' | sort | tail -1 || true)"
    if [[ -z "$tag" ]]; then log "codigo: no hay imagen rollback-*; se omite"; return 0; fi
    out="$DIR_LOCAL/hotclick-imagen-$AHORA_UTC.tar.gz.age"; PARCIALES+=("$out")
    docker save "$IMAGEN_REPO:$tag" | gzip -1 | age -r "$AGE_R" -o "$out" || die "codigo: falló docker save"
    subir "$out" "$REMOTO/imagenes"
    rm -f -- "$out"
    log "codigo: imagen $tag subida"
    rotar_remoto "$REMOTO/imagenes" "$IMAGEN_KEEP"
  fi
}

# ---------- Principal ----------
uso() { echo "uso: $0 {bd|config|archivos|secretos|codigo|nocturno|semanal}" >&2; exit 2; }

al_salir() {
  local rc=$?
  if (( rc != 0 )); then
    latido "$HB" /fail
    # La marca habla solo de la base: si ya se subió, un fallo posterior avisa por latido y Telegram.
    case "$CMD" in bd|nocturno) [[ "$BD_SUBIDA" == 1 ]] || marcar respaldo-fallo;; esac
    alertar "[ALERTA] HotClick respaldo $CMD falló (ver registro en el servidor)"
  fi
  limpiar
}

main() {
  CMD="${1:-}"
  case "$CMD" in bd|config|archivos|secretos|codigo|nocturno|semanal) ;; *) uso;; esac
  case "$CMD" in nocturno) HB="$HEARTBEAT";; semanal) HB="$HEARTBEAT_SEMANAL";; esac
  touch "$LOG" 2>/dev/null && chmod 600 "$LOG" 2>/dev/null || true
  if command -v flock >/dev/null; then
    exec 9>"${RESPALDO_LOCK:-/run/lock/hotclick-respaldo-drive.lock}"
    flock -n 9 || die "ya hay otro respaldo corriendo"
  fi
  # Si algo falla: latido /fail + Telegram. Siempre limpia temporales.
  trap al_salir EXIT
  latido "$HB" /start
  log "inicio $CMD"
  preparar
  case "$CMD" in
    bd) capa_bd;; config) capa_config;; archivos) capa_archivos;;
    secretos) capa_secretos;; codigo) capa_codigo;;
    nocturno) capa_bd; capa_config; capa_archivos;;
    semanal) capa_codigo; capa_secretos;;
  esac
  log "fin OK $CMD"
  latido "$HB" ""
}

main "$@"
