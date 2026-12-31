import type { ContenidoEnRevision } from '@/services/contenidoService'

/** Ayudas puras para la cola de revisión: unir páginas ya abiertas y saber si falta por cargar. */

/** Une los items de las páginas pedidas quitando los ids repetidos; conserva el primer orden de aparición. */
export function unirPaginas(paginas: ContenidoEnRevision[][]): ContenidoEnRevision[] {
  const vistas = new Set<number>()
  const unidas: ContenidoEnRevision[] = []
  for (const pagina of paginas) {
    for (const item of pagina) {
      const id = item.contenido.id
      if (vistas.has(id)) continue
      vistas.add(id)
      unidas.push(item)
    }
  }
  return unidas
}

/** Dice si todavía hay publicaciones por pedir; con total ausente o inválido no se ofrece cargar más. */
export function faltanPorCargar(cargados: number, total: number | null | undefined): boolean {
  if (typeof total !== 'number' || !Number.isFinite(total)) return false
  return cargados < total
}

/** Total según la última respuesta: otro admin pudo moderar mientras tanto. */
export function totalVigente(paginas: { total?: number }[]): number | null {
  return paginas.at(-1)?.total ?? null
}

/** Hay siguiente página si la última trajo algo y su total aún no está cubierto. */
export function haySiguiente(paginas: { items: ContenidoEnRevision[]; total?: number }[]): boolean {
  if (!paginas.at(-1)?.items.length) return false
  return faltanPorCargar(unirPaginas(paginas.map((p) => p.items)).length, totalVigente(paginas))
}
