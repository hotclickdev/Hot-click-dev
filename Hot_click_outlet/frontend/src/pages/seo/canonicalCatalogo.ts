const SITIO = 'https://hotclick.lat'

/** Canónica de /productos: la de la marca si se filtra solo por una; si no, la lista de categorías (el catálogo mezclado ya no existe). */
export function hrefCanonicalCatalogo(marcaId: string | null): string {
  return marcaId ? `${SITIO}/productos?marcaId=${encodeURIComponent(marcaId)}` : `${SITIO}/categorias`
}
