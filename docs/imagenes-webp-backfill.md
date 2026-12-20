# Fotos existentes y WebP: decisión sobre el backfill

Decisión: **no se convierte nada en el servidor** y no hay endpoint ni runner de backfill en este PR.

- Java no escribe WebP con ImageIO (solo hay lector, TwelveMonkeys). Las opciones son librerías nativas o con binarios
  (`cwebp`), que se descartaron por la regla de «sin librerías nativas nuevas» y por superficie de CI/dependencias.
- Convertir en sitio un `.jpg`/`.png` a `.webp` cambia la clave del objeto, y las URLs guardadas en la base (productos,
  galería, logos, contenido, etc.) llevan esa extensión: haría falta una migración multi-tabla. Se evita.
- Las fotos antiguas ya se sirven livianas: las tarjetas piden `/api/img?w=` (JPEG redimensionado, caché inmutable) y
  caen a la original si falla. Las fotos nuevas (WebP) usan la miniatura `<clave>_t.webp`.
- Una foto antigua se convierte sola cuando el vendedor la vuelve a subir (editar producto y elegir la foto).
- Si más adelante se quiere, la opción segura es un script fuera del servidor (estación controlada, `cwebp`, modo
  dry-run por defecto) que solo escriba `productos/<uuid>_t.webp` junto a cada JPG/PNG, sin tocar originales ni la base,
  y luego ampliar `CLAVE_CON_MINIATURA` de `imageUtils.ts`/`MiniaturaImagenService` a esas claves.
