/**
 * Rutas que el service worker (Workbox) NO debe responder con el index.html de la SPA.
 *
 * `/para-negocios` es una landing estática servida por Spring (LandingParaNegociosController), no una ruta de React.
 *
 * Workbox prueba cada expresión contra `pathname + search` (no solo el pathname). Por eso la regla tiene que admitir
 * `?` después de la ruta: con `(\/|$)` una URL como `/para-negocios?plan=pyme` o `/para-negocios?utm_source=…` (enlaces de
 * campañas y redirecciones 301 desde /vender, /emprende o /para-pymes, que conservan el query) no coincidía, el SW
 * respondía con la SPA y el visitante que vuelve veía «Esta página no existe».
 *
 * `/pos`, `/pos/caja` y `/pos/historial` son direcciones viejas que el servidor redirige a /caja. `/pos/pago` sí es de React.
 */
export const NAVIGATE_FALLBACK_DENYLIST: RegExp[] = [
  /^\/para-negocios(\/|\?|$)/,
  /^\/pos(\/(caja|historial))?\/?(\?|$)/,
]
