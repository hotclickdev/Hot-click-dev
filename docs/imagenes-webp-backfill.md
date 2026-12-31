# Fotos existentes y WebP: decisión sobre el backfill

Decisión: **no se convierte nada en el servidor** y no hay endpoint ni runner de backfill en este PR.

- Java no escribe WebP con ImageIO (solo hay lector, TwelveMonkeys). Las opciones son librerías nativas o con binarios
  (`cwebp`), que se descartaron por la regla de «sin librerías nativas nuevas» y por superficie de CI/dependencias.
- Convertir en sitio un `.jpg`/`.png` a `.webp` cambia la clave del objeto, y las URLs guardadas en la base (productos,
  galería, logos, contenido, etc.) llevan esa extensión: haría falta una migración multi-tabla. Se evita.
- Las fotos antiguas ya se sirven livianas: las tarjetas piden `/api/img?w=` (JPEG redimensionado, caché inmutable) y
  caen a la original si falla. Las fotos nuevas (WebP) usan la miniatura `<clave>_t.webp`.
- Una foto antigua se convierte sola cuando el vendedor la vuelve a subir (editar producto y elegir la foto).
- Para las miniaturas de las fotos que no la tienen existe `scripts/miniaturas-fotos-antiguas.sh` (fuera del servidor,
  ImageMagick, simulacro por defecto). Solo agrega `productos/<uuid>_t.webp`; no toca originales ni la base.
  No se ha ejecutado. Orden: simulacro, `--aplicar` hasta que no queden, y recién entonces encender la bandera.
- El script no es de una sola vez. Siguen entrando JPG/PNG sin miniatura (navegador sin codificador WebP, foto que no
  mejora al convertirla o falla la conversión, capturas, importaciones y páginas de PDF). Con la bandera encendida, cada
  una suma un pedido fallido y se ve por el respaldo hasta que se vuelva a correr el script.
- Encender la bandera es un cambio de código, no una variable al compilar: `static/` se commitea, el control E3 compila
  sin ella y el siguiente lote la apagaría sin aviso. Hace falta un PR que cambie la condición de `tieneMiniatura`
  (`imageUtils.ts`) para que quede encendida salvo `VITE_FF_MINIATURAS_ANTIGUAS=false`, y compilarlo en un lote.
