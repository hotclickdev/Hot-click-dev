/**
 * Páginas del comprador que no pintan su propio `<title>`: se quedaban con el de la portada (N-052).
 * Solo rutas cuya página NO usa `Seo` ni `Helmet` con título: React 19 no reemplaza etiquetas, dejaría dos `<title>`.
 */
const TITULOS: ReadonlyArray<readonly [RegExp, string]> = [
  [/^\/login$/, 'nav.ingresar'],
  [/^\/registro$/, 'nav.crearCuenta'],
  [/^\/carrito$/, 'cart.tituloVacio'],
  [/^\/checkout$/, 'checkout.title'],
  [/^\/wishlist$/, 'nav.wishlist'],
  [/^\/perfil$/, 'nav.perfil'],
  [/^\/mis-pedidos(\/[^/]+)?$/, 'nav.misPedidos'],
]

/** Clave i18n del título de la ruta, o `null` si la página pinta el suyo. */
export function claveTituloRuta(pathname: string): string | null {
  const ruta = pathname.length > 1 ? pathname.replace(/\/+$/, '') : pathname
  return TITULOS.find(([patron]) => patron.test(ruta))?.[1] ?? null
}
