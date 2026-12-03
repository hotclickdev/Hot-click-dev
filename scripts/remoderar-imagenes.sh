#!/usr/bin/env bash
# Re-moderación de las fotos de producto ya publicadas (~470) con el filtro de imágenes.
#
# Qué hace: llama en lotes a POST /api/admin/imagenes/remoderar hasta que no queden fotos sin analizar.
# Solo REGISTRA el veredicto (modo sombra): no despublica, no borra y no cambia ningún producto.
# Lo dudoso o rechazado aparece en el panel: Plataforma → Revisar → Imágenes, para que un ADMIN decida.
#
# Costo aproximado: ~USD 1–2 por las ~470 fotos (Claude Haiku + SafeSearch, este último casi siempre gratis).
# Se puede cortar y volver a correr: retoma donde quedó (no repite fotos ya analizadas).
#
# Uso (NO se corre solo; lo lanza el dueño a mano):
#   HOTCLICK_URL=https://hotclick.lat ADMIN_TOKEN='<access token de un ADMIN>' ./scripts/remoderar-imagenes.sh
#
# Variables:
#   HOTCLICK_URL  base del sitio (obligatoria)
#   ADMIN_TOKEN   access token JWT de una cuenta ADMIN (obligatoria; no se guarda en ningún lado)
#   LOTE          fotos por llamada (por defecto 10; cada foto tarda 2–4 s y el proxy corta a los ~60 s)
#   PAUSA         segundos entre lotes (por defecto 2)
set -euo pipefail

: "${HOTCLICK_URL:?Definí HOTCLICK_URL, por ejemplo https://hotclick.lat}"
: "${ADMIN_TOKEN:?Definí ADMIN_TOKEN con el access token de un ADMIN}"
LOTE="${LOTE:-10}"
PAUSA="${PAUSA:-2}"

command -v curl >/dev/null || { echo "Falta curl" >&2; exit 1; }
command -v jq >/dev/null || { echo "Falta jq" >&2; exit 1; }

total=0
while true; do
  respuesta="$(curl -sS --fail-with-body -X POST \
    -H "Authorization: Bearer ${ADMIN_TOKEN}" \
    "${HOTCLICK_URL%/}/api/admin/imagenes/remoderar?limite=${LOTE}")" || {
      echo "Error llamando al endpoint:" >&2
      echo "${respuesta:-sin respuesta}" >&2
      exit 1
    }
  procesadas="$(jq -r '.data.procesadas // 0' <<<"$respuesta")"
  fallidas="$(jq -r '.data.fallidas // 0' <<<"$respuesta")"
  restantes="$(jq -r '.data.restantes // 0' <<<"$respuesta")"
  total=$((total + procesadas))
  echo "Lote: ${procesadas} analizadas, ${fallidas} sin leer, ${restantes} pendientes (total ${total})"
  if [ "$restantes" -eq 0 ]; then
    break
  fi
  if [ "$procesadas" -eq 0 ] && [ "$fallidas" -gt 0 ]; then
    echo "Ninguna foto se pudo leer en este lote; se corta para no repetir errores." >&2
    exit 1
  fi
  sleep "$PAUSA"
done

echo "Listo. Conteos por estado:"
jq '.data.conteos' <<<"$respuesta"
