#!/usr/bin/env bash
# ============================================================
# HOTCLICK — Prueba de restauración en un Postgres LOCAL DESECHABLE
# ============================================================
# Corre en la PC (Git Bash en Windows, o Linux/WSL). Nunca toca producción:
#   - crea un clúster nuevo con initdb en una carpeta temporal,
#   - lo levanta SOLO en 127.0.0.1 y en un puerto alto,
#   - restaura ahí, verifica y lo apaga y borra al terminar.
#
# Uso:
#   prueba-restauracion-local.sh --archivo <hotclick-bd-*.dump.age | *.dump>
#       [--identidad <archivo de llave age privada>]   # obligatorio si el dump es .age
#       [--manifiesto <hotclick-bd-*.manifest.json.age | .json>]
#       [--informe-dir <carpeta>]                      # dónde dejar el informe (def. carpeta temporal)
#       [--conservar]                                  # no borra el clúster (solo para diagnosticar;
#                                                      # con un dump real, borralo apenas termines)
#
# Variables:
#   PG_BIN     carpeta con initdb, pg_ctl, pg_restore, psql. Si no se da, se buscan en el PATH.
#   PRUEBA_PUERTO  (def. 55432)
#   TABLAS_CLAVE   lista separada por espacios (igual que el servidor)
#
# La llave privada se lee del archivo indicado y nunca se copia ni se imprime.
# El dump descifrado nunca se escribe a disco: age -d | pg_restore en tubería.
# Resultado: imprime OK/FALLA, el tiempo total (para medir el RTO) y deja un
# informe sin datos personales FUERA del repo (carpeta temporal o --informe-dir).
# Con un dump real: no correrlo en una PC compartida ni dentro de un clon del repo.
set -euo pipefail
umask 077

PG_BIN="${PG_BIN:-}"
if [[ -z "$PG_BIN" ]]; then
  _pr="$(command -v pg_restore || true)"
  [[ -n "$_pr" ]] || { echo "prueba: FALLA: definí PG_BIN (carpeta de initdb/pg_ctl/pg_restore/psql) o ponelos en el PATH" >&2; exit 1; }
  PG_BIN="$(dirname "$_pr")"
fi
INFORME_DIR="${PRUEBA_INFORME_DIR:-${TMPDIR:-${TEMP:-/tmp}}}"
PUERTO="${PRUEBA_PUERTO:-55432}"
TABLAS_CLAVE="${TABLAS_CLAVE:-hot_click_usuario_tb hot_click_empresa_tb hot_click_producto_tb hot_click_pedido_tb hot_click_pedido_item_tb hot_click_pago_tb hot_click_comprobante_fiscal_tb flyway_schema_history}"
ARCHIVO=""; IDENTIDAD=""; MANIF=""; CONSERVAR=0

die() { echo "prueba: FALLA: $*" >&2; exit 1; }
log() { echo "prueba: $*"; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --archivo) ARCHIVO="${2:-}"; shift 2;;
    --identidad) IDENTIDAD="${2:-}"; shift 2;;
    --manifiesto) MANIF="${2:-}"; shift 2;;
    --informe-dir) INFORME_DIR="${2:-}"; shift 2;;
    --conservar) CONSERVAR=1; shift;;
    *) die "argumento desconocido: $1";;
  esac
done
[[ -r "$ARCHIVO" ]] || die "uso: --archivo <dump> [--identidad <llave>] [--manifiesto <json>]"
[[ -d "$INFORME_DIR" && -w "$INFORME_DIR" ]] || die "no se puede escribir en la carpeta del informe"
if git -C "$INFORME_DIR" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  die "la carpeta del informe está dentro de un repo git; usá otra con --informe-dir"
fi
if ! [[ "$PUERTO" =~ ^[0-9]+$ ]] || (( PUERTO <= 1024 )); then die "PRUEBA_PUERTO inválido"; fi

ext() { [[ -x "$PG_BIN/$1" || -x "$PG_BIN/$1.exe" ]] || die "no encuentro $1 en PG_BIN"; }
for c in initdb pg_ctl pg_restore psql; do ext "$c"; done
INITDB="$PG_BIN/initdb"; PG_CTL="$PG_BIN/pg_ctl"; PG_RESTORE="$PG_BIN/pg_restore"; PSQL="$PG_BIN/psql"

# Nada de variables PG* heredadas que puedan desviar la conexión a otro servidor.
for v in $(env | grep -oE '^PG[A-Z]+=' | tr -d '=' || true); do unset "$v"; done

cifrado=0
if [[ "$(head -c 21 "$ARCHIVO")" == "age-encryption.org/v1" ]]; then
  cifrado=1
  command -v age >/dev/null || die "falta age"
  [[ -r "$IDENTIDAD" ]] || die "el dump está cifrado: pasá --identidad <archivo con la llave privada age>"
fi

# Verificación de sha256 si está el archivo al lado.
SHA="${ARCHIVO%.dump.age}.sha256"
if [[ -f "$SHA" ]]; then
  ( cd "$(dirname "$ARCHIVO")" && grep -F "$(basename "$ARCHIVO")" "$(basename "$SHA")" | sha256sum -c --quiet - ) \
    || die "sha256 no coincide: archivo corrupto"
  log "sha256 OK"
fi

leer() {  # descifra a stdout si hace falta
  if (( cifrado )); then age -d -i "$IDENTIDAD" "$1"; else cat "$1"; fi
}

INICIO=$(date +%s)
BASE="$(mktemp -d)"; : >"$BASE/.prueba-restauracion"
DATA="$BASE/data"; LOGPG="$BASE/postgres.log"
detener() {
  "$PG_CTL" -D "$DATA" -m fast stop >/dev/null 2>&1 || true
  if (( CONSERVAR == 0 )) && [[ -f "$BASE/.prueba-restauracion" ]]; then rm -r -- "$BASE" 2>/dev/null || true
  else log "clúster conservado en $BASE (borralo cuando termines)"; fi
}
trap detener EXIT

log "creando clúster desechable (puerto $PUERTO, solo 127.0.0.1)"
"$INITDB" -D "$DATA" -U drill --auth=trust -E UTF8 --locale=C >/dev/null 2>&1 || die "initdb falló"
"$PG_CTL" -D "$DATA" -l "$LOGPG" -w -t 60 -o "-p $PUERTO -c listen_addresses=127.0.0.1" start >/dev/null || die "no arrancó el clúster local"
CONN=(-h 127.0.0.1 -p "$PUERTO" -U drill)
"$PSQL" "${CONN[@]}" -d postgres -X -q -c "CREATE DATABASE hotclick_drill;" >/dev/null

# Lista primero: detecta llave equivocada o dump corrupto antes de restaurar.
if ! leer "$ARCHIVO" | { "$PG_RESTORE" --list >"$BASE/toc.txt" 2>"$BASE/list.err"; echo $? >"$BASE/rc"; cat >/dev/null; }; then
  die "no se pudo descifrar (¿llave equivocada o archivo dañado?)"
fi
if [[ "$(cat "$BASE/rc")" != "0" ]]; then
  grep -q "unsupported version" "$BASE/list.err" && die "pg_restore de esta PC es más viejo que el Postgres del servidor; instalá el cliente de la misma versión mayor (ver docs/infra/recuperacion-desastres.md)"
  die "pg_restore --list falló: dump inválido"
fi
log "TOC OK ($(grep -cv '^;' "$BASE/toc.txt") entradas)"

# Extensiones que pide el dump y que esta instalación no tiene (p. ej. vector).
faltan=""
while read -r e; do
  [[ -n "$e" ]] || continue
  ok="$("$PSQL" "${CONN[@]}" -d postgres -X -A -t -c "SELECT 1 FROM pg_available_extensions WHERE name='$e';")"
  [[ "$ok" == "1" ]] || faltan="$faltan $e"
done < <(grep -oE 'EXTENSION - [a-z_]+' "$BASE/toc.txt" | awk '{print $3}' | sort -u || true)
[[ -z "$faltan" ]] || log "AVISO: faltan extensiones en esta PC:$faltan (lo que dependa de ellas va a fallar)"

log "restaurando..."
set +e
leer "$ARCHIVO" | "$PG_RESTORE" "${CONN[@]}" -d hotclick_drill --no-owner --no-acl 2>"$BASE/restore.err"
set -e
ERRORES="$(grep -c 'error:' "$BASE/restore.err" || true)"

q() { "$PSQL" "${CONN[@]}" -d hotclick_drill -X -A -t -v ON_ERROR_STOP=1 -c "$1"; }

# Conteos y Flyway.
declare -A CONTEO
for t in $TABLAS_CLAVE; do
  [[ "$t" =~ ^[a-z_][a-z0-9_]*$ ]] || die "tabla inválida: $t"
  CONTEO[$t]="$(q "SELECT CASE WHEN to_regclass('public.$t') IS NULL THEN -1 ELSE (SELECT count(*) FROM public.$t) END;")"
done
FLYWAY="$(q "SELECT coalesce(max(version::int)::text,'') FROM public.flyway_schema_history WHERE success AND version ~ '^[0-9]+\$';" 2>/dev/null || echo "")"
FALLIDAS="$(q "SELECT count(*) FROM public.flyway_schema_history WHERE NOT success;" 2>/dev/null || echo "?")"

FALLOS=()
[[ -n "$FLYWAY" ]] || FALLOS+=("no hay flyway_schema_history restaurada")
[[ "$FALLIDAS" == "0" ]] || FALLOS+=("Flyway con migraciones fallidas: $FALLIDAS")
for t in hot_click_usuario_tb hot_click_pedido_tb flyway_schema_history; do
  [[ " $TABLAS_CLAVE " == *" $t "* ]] || continue
  [[ "${CONTEO[$t]}" != "-1" ]] || FALLOS+=("falta la tabla $t")
done
(( ERRORES == 0 )) || FALLOS+=("pg_restore reportó $ERRORES errores (ver $BASE/restore.err con --conservar)")

# Comparación contra el manifiesto que generó el servidor.
COMPARACION=""
if [[ -n "$MANIF" ]]; then
  [[ -r "$MANIF" ]] || die "no se puede leer el manifiesto"
  if [[ "$(head -c 21 "$MANIF")" == "age-encryption.org/v1" ]]; then
    MJSON="$(age -d -i "$IDENTIDAD" "$MANIF")"
  else MJSON="$(cat "$MANIF")"; fi
  mfly="$(grep -oE '"flyway_version":"[0-9]*"' <<<"$MJSON" | grep -oE '[0-9]+' || true)"
  [[ "$mfly" == "$FLYWAY" ]] || FALLOS+=("versión Flyway $FLYWAY distinta del manifiesto ($mfly)")
  for t in $TABLAS_CLAVE; do
    esperado="$(grep -oE "\"$t\":-?[0-9]+" <<<"$MJSON" | cut -d: -f2 || true)"
    [[ -n "$esperado" ]] || continue
    real="${CONTEO[$t]}"
    COMPARACION+="$t esperado=$esperado restaurado=$real"$'\n'
    # El manifiesto se toma segundos antes del dump: se tolera 1 % hacia abajo.
    if (( esperado > 0 )) && (( real * 100 < esperado * 99 )); then FALLOS+=("$t: $real filas, el manifiesto decía $esperado"); fi
  done
fi

FIN=$(date +%s); DUR=$(( FIN - INICIO ))
INFORME="$INFORME_DIR/prueba-restauracion-$(date +%Y%m%d-%H%M%S).txt"
{
  echo "Prueba de restauración HotClick — $(date '+%F %T')"
  echo "archivo: $(basename "$ARCHIVO") ($(wc -c <"$ARCHIVO") bytes, cifrado=$cifrado)"
  echo "postgres local: $("$PSQL" --version | head -1)"
  echo "flyway versión: ${FLYWAY:-?}  fallidas: $FALLIDAS"
  echo "errores pg_restore: $ERRORES"
  for t in $TABLAS_CLAVE; do echo "conteo $t: ${CONTEO[$t]}"; done
  [[ -z "$COMPARACION" ]] || { echo "--- contra manifiesto ---"; printf '%s' "$COMPARACION"; }
  echo "duración total (descifrar + restaurar + verificar): ${DUR}s"
  if (( ${#FALLOS[@]} )); then echo "RESULTADO: FALLA"; printf ' - %s\n' "${FALLOS[@]}"; else echo "RESULTADO: OK"; fi
} | tee "$INFORME"
log "informe: $INFORME"
(( ${#FALLOS[@]} == 0 )) || exit 1
