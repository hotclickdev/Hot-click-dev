/** Un ítem del contenido de la tienda (`GET /api/tienda/{slug}/contenido`). */
export type ItemContenido = {
  id: string
  titulo: string
  tipo: string
  posterUrl: string | null
  videoUrl: string | null
  videoArchivoUrl: string | null
}

/** Solo enlaces https/http o rutas del propio sitio: nunca `javascript:` ni `data:`. */
export function urlSegura(valor: unknown): string | null {
  if (typeof valor !== 'string') return null
  const limpio = valor.trim()
  if (!limpio) return null
  if (limpio.startsWith('/') && !limpio.startsWith('//')) return limpio
  try {
    const u = new URL(limpio)
    return u.protocol === 'https:' || u.protocol === 'http:' ? u.href : null
  } catch {
    return null
  }
}

/** Acepta `{items}` (ya desenvuelto), `{success, data:{items}}` o una lista directa. */
export function itemsDesdeRespuesta(data: unknown): ItemContenido[] {
  const raiz = data && typeof data === 'object' && 'data' in data && !('items' in data)
    ? (data as { data: unknown }).data
    : data
  const lista = Array.isArray(raiz)
    ? raiz
    : raiz && typeof raiz === 'object' && Array.isArray((raiz as { items?: unknown }).items)
      ? (raiz as { items: unknown[] }).items
      : []
  const items: ItemContenido[] = []
  lista.forEach((crudo, i) => {
    if (typeof crudo !== 'object' || crudo === null) return
    const c = crudo as Record<string, unknown>
    items.push({
      id: String(c.id ?? i),
      titulo: typeof c.titulo === 'string' ? c.titulo.trim() : '',
      tipo: typeof c.tipo === 'string' ? c.tipo : '',
      posterUrl: urlSegura(c.posterUrl),
      videoUrl: urlSegura(c.videoUrl),
      videoArchivoUrl: urlSegura(c.videoArchivoUrl),
    })
  })
  return items
}

export function tieneVideo(item: ItemContenido): boolean {
  return item.videoUrl != null || item.videoArchivoUrl != null
}
