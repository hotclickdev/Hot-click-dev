import api from './api'

export type OcasionPublica = { slug: string; nombre: string }

const SLUG_VALIDO = /^[a-z0-9-]+$/

/** Deja solo las ocasiones con forma válida; cualquier otra respuesta (HTML, objeto, nulo) es «sin ocasiones». */
export function leerOcasiones(data: unknown): OcasionPublica[] {
  if (!Array.isArray(data)) return []
  const vistas = new Set<string>()
  return data.flatMap((fila: unknown) => {
    if (!fila || typeof fila !== 'object') return []
    const { slug, nombre } = fila as Record<string, unknown>
    if (typeof slug !== 'string' || !SLUG_VALIDO.test(slug) || vistas.has(slug)) return []
    vistas.add(slug)
    return [{ slug, nombre: typeof nombre === 'string' ? nombre.trim() : '' }]
  })
}

export const ocasionesService = {
  /** `GET /api/public/ocasiones`. El endpoint llega en otra fase: hoy responde 404 y quien llama oculta la sección. */
  listar: (signal?: AbortSignal) => api.get('/public/ocasiones', { signal }).then((r) => leerOcasiones(r.data)),
}
