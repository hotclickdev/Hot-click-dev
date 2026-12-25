#!/usr/bin/env bash
# DAST al merge: la app ya está en 127.0.0.1:8080 con perfil dev, dentro del propio runner.
# Nunca apuntar a producción ni a hosts externos.
#
# Qué rompe el job:
#   1. Cualquier regla marcada FAIL en .zap/rules.tsv (ZAP devuelve 1).
#   2. Cualquier alerta de riesgo ALTO no aceptada como IGNORE en .zap/rules.tsv
#      (scripts/eng-gates/zap-high-gate.mjs sobre el reporte JSON).
#   3. Un error de ZAP (código >= 2) o un reporte ausente.
# Las reglas en WARN/INFO (línea base aceptada) se reportan pero no bloquean (-I).
# Antes el script trataba el código 1 (FAIL) como éxito y no había reglamento: nunca fallaba.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="$ROOT/zap-out"
RULES="$ROOT/.zap/rules.tsv"
# Imagen "stable" fijada por digest (2026-12-25). Actualizar el digest a propósito.
ZAP_IMAGE="ghcr.io/zaproxy/zaproxy:stable@sha256:d0fa70b1d435b883ed66ab97f8b50a5406dc75e9fbaeef80a8884293c8f9437c"
TARGET="http://127.0.0.1:8080"

mkdir -p "$OUT"
chmod 777 "$OUT"
# zap-baseline solo lee el reglamento desde /zap/wrk.
cp "$RULES" "$OUT/rules.tsv"

curl -fsS "$TARGET/api/health" >/dev/null

set +e
docker run --rm --network host \
  -v "$OUT:/zap/wrk:rw" \
  "$ZAP_IMAGE" \
  zap-baseline.py -t "$TARGET" -c rules.tsv -I -m 5 -J zap-report.json -r zap-report.html
code=$?
set -e

case "$code" in
  0) ;;
  1)
    echo "ZAP FAIL — saltó una regla marcada FAIL en .zap/rules.tsv. Reporte en zap-out/zap-report.html"
    exit 1
    ;;
  *)
    echo "ZAP FAIL — error de ejecución (código $code). Reporte en zap-out/"
    exit "$code"
    ;;
esac

if [[ ! -s "$OUT/zap-report.json" ]]; then
  echo "ZAP FAIL — no se generó zap-report.json"
  exit 1
fi

node "$ROOT/scripts/eng-gates/zap-high-gate.mjs" "$OUT/zap-report.json" "$RULES"
echo "ZAP baseline OK — sin FAIL del reglamento y sin altas nuevas."
