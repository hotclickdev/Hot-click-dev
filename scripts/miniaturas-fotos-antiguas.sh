#!/usr/bin/env bash
# Miniaturas WebP (480 px) para las fotos de producto que no la tienen: productos/<uuid>.<ext> -> productos/<uuid>_t.webp
#
# NO se corre solo. Por defecto SOLO CUENTA (no descarga ni sube nada); escribe únicamente con --aplicar.
# Solo agrega objetos _t.webp: no borra ni sobrescribe fotos, no toca la base y se puede cortar y volver a correr.
# Correrlo desde una estación controlada, no en el servidor de la app. Ver docs/imagenes-webp-backfill.md.
#
# Uso:
#   AWS_S3_BUCKET=<bucket> ./scripts/miniaturas-fotos-antiguas.sh             # simulacro
#   AWS_S3_BUCKET=<bucket> ./scripts/miniaturas-fotos-antiguas.sh --aplicar   # genera y sube
#
# Variables:
#   AWS_S3_BUCKET    bucket público de fotos (obligatoria; las credenciales son las normales del AWS CLI)
#   AWS_S3_ENDPOINT  solo para proveedores compatibles con S3
#   ACL              ACL del objeto nuevo (por defecto public-read; "ninguna" si el bucket publica por política)
#   LIMITE           máximo de miniaturas por corrida (por defecto 50)
#   MAX_FALLOS       fallos seguidos que cortan la corrida (por defecto 5). Si las que fallan son fotos dañadas y no
#                    un problema de permisos, subirlo para pasar de ellas.
#
# Se puede repetir cuando haga falta: las subidas nuevas en JPG/PNG tampoco traen miniatura.
# Requiere: aws; con --aplicar, además ImageMagick 7 (magick).
set -euo pipefail

aplicar=0
case "${1:-}" in
  "") ;;
  --aplicar) aplicar=1 ;;
  *) echo "Uso: $0 [--aplicar]" >&2; exit 2 ;;
esac

: "${AWS_S3_BUCKET:?Definí AWS_S3_BUCKET con el bucket público de fotos}"
ACL="${ACL:-public-read}"
LIMITE="${LIMITE:-50}"
MAX_FALLOS="${MAX_FALLOS:-5}"
MAX_BYTES=153600 # mismo tope que la miniatura de una subida nueva (150 KB)

command -v aws >/dev/null || { echo "Falta aws" >&2; exit 1; }
if [ "$aplicar" -eq 1 ]; then
  command -v magick >/dev/null || { echo "Falta ImageMagick (magick)" >&2; exit 1; }
fi

s3() {
  if [ -n "${AWS_S3_ENDPOINT:-}" ]; then
    aws --endpoint-url "$AWS_S3_ENDPOINT" "$@"
  else
    aws "$@"
  fi
}

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

s3 s3api list-objects-v2 --bucket "$AWS_S3_BUCKET" --prefix productos/ \
  --query 'Contents[].Key' --output text | tr '\t\r' '\n\n' >"$tmp/claves"

uuid='[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}'
grep -Ei "^productos/${uuid}\.(jpg|jpeg|png|webp)$" "$tmp/claves" >"$tmp/fotos" || true
# Pendientes: fotos cuya miniatura no está en el listado.
awk 'NR==FNR { existe[$0] = 1; next }
     { mini = $0; sub(/\.[^.]*$/, "_t.webp", mini); if (!(mini in existe)) print }' \
  "$tmp/claves" "$tmp/fotos" >"$tmp/pendientes"

total="$(wc -l <"$tmp/pendientes" | tr -d ' ')"
echo "Fotos sin miniatura: ${total}"
if [ "$aplicar" -eq 0 ]; then
  echo "Simulacro: no se descargó ni subió nada. Para generar hasta ${LIMITE}, repetir con --aplicar."
  exit 0
fi

opciones_acl=()
[ "$ACL" = "ninguna" ] || opciones_acl=(--acl "$ACL")

hechas=0
fallidas=0
seguidas=0
cortada=0
while IFS= read -r clave; do
  [ "$hechas" -lt "$LIMITE" ] || break
  # LIMITE solo cuenta las subidas: sin este corte, sin permiso de escritura se descargaría todo el bucket.
  if [ "$seguidas" -ge "$MAX_FALLOS" ]; then
    cortada=1
    break
  fi
  ext="$(tr '[:upper:]' '[:lower:]' <<<"${clave##*.}")"
  [ "$ext" != "jpg" ] || ext=jpeg
  mini="${clave%.*}_t.webp"
  # El formato va explícito para que ImageMagick no lo adivine por el contenido; [0] = primer cuadro.
  if s3 s3api get-object --bucket "$AWS_S3_BUCKET" --key "$clave" "$tmp/original" >/dev/null \
    && (cd "$tmp" && magick "${ext}:original[0]" -auto-orient -resize '480x480>' -strip -quality 80 webp:mini) \
    && [ "$(wc -c <"$tmp/mini")" -le "$MAX_BYTES" ] \
    && s3 s3api put-object --bucket "$AWS_S3_BUCKET" --key "$mini" --body "$tmp/mini" \
         --content-type image/webp ${opciones_acl[@]+"${opciones_acl[@]}"} >/dev/null; then
    hechas=$((hechas + 1))
    seguidas=0
  else
    fallidas=$((fallidas + 1))
    seguidas=$((seguidas + 1))
    echo "Sin miniatura: $clave" >&2
  fi
  rm -f "$tmp/original" "$tmp/mini"
done <"$tmp/pendientes"

echo "Listo: ${hechas} miniaturas subidas, ${fallidas} fallidas, quedan $((total - hechas))."
if [ "$cortada" -eq 1 ]; then
  echo "Corrida cortada tras ${seguidas} fallos seguidos. Revisar permisos y ACL antes de repetir." >&2
  exit 1
fi
