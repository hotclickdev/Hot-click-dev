import type { ContenidoPublico, ProductoContenido } from '@/services/contenidoPublicoService'
import type { Producto } from '@/types/producto'
import { esVideoPermitido } from '@/utils/videoPermitido'

const CLAVE_GUARDADOS = 'hc-contenido-guardado'
const CLAVE_SEGUIDAS = 'hc-tiendas-seguidas'
const MAX_GUARDADOS = 200

/**
 * Los archivos y las fotos del vendedor solo se usan si son https o rutas propias del sitio.
 * Cualquier otro esquema (`javascript:`, `data:`, `http:` abierto) se descarta.
 */
export function urlMedioSegura(url: string | null | undefined): string | null {
  const limpia = url?.trim()
  if (!limpia) return null
  if (limpia.startsWith('/') && !limpia.startsWith('//')) return limpia
  try {
    const u = new URL(limpia)
    return u.protocol === 'https:' ? u.href : null
  } catch {
    return null
  }
}

/** Foto de portada del contenido: el póster del video, si no la primera imagen. */
export function portadaDeContenido(c: Pick<ContenidoPublico, 'posterUrl' | 'imagenes'>): string | null {
  return urlMedioSegura(c.posterUrl) ?? urlMedioSegura(c.imagenes[0])
}

export type MedioContenido =
  | { tipo: 'archivo'; src: string; poster: string | null }
  | { tipo: 'enlace'; url: string }
  | { tipo: 'ninguno' }

/** Qué se muestra como medio: el archivo propio manda; el enlace solo si es de YouTube, Instagram o TikTok por https. */
export function medioDeContenido(c: Pick<ContenidoPublico, 'videoArchivoUrl' | 'videoUrl' | 'posterUrl'>): MedioContenido {
  const archivo = urlMedioSegura(c.videoArchivoUrl)
  if (archivo) return { tipo: 'archivo', src: archivo, poster: urlMedioSegura(c.posterUrl) }
  const enlace = c.videoUrl?.trim()
  if (enlace && esVideoPermitido(enlace)) return { tipo: 'enlace', url: enlace }
  return { tipo: 'ninguno' }
}

/** Producto mínimo para el carrito a partir de lo que trae el contenido, mientras llega la ficha completa. */
export function productoMinimo(p: ProductoContenido, empresaNombre: string, empresaSlug: string): Producto {
  return {
    id: p.id, nombre: p.nombre, precio: p.precio, precioVenta: p.precio, imagenUrl: p.imagenUrl ?? '',
    empresaNombre: empresaNombre || null, empresaSlug: empresaSlug || null,
  } as Producto
}

type Almacen = Pick<Storage, 'getItem' | 'setItem'>

function leerLista(clave: string, almacen: Almacen | undefined): string[] {
  try {
    const crudo = almacen?.getItem(clave)
    const datos: unknown = crudo ? JSON.parse(crudo) : []
    return Array.isArray(datos) ? datos.filter((x): x is string => typeof x === 'string') : []
  } catch {
    return []
  }
}

function escribirLista(clave: string, lista: string[], almacen: Almacen | undefined): void {
  try {
    almacen?.setItem(clave, JSON.stringify(lista.slice(-MAX_GUARDADOS)))
  } catch { /* sin espacio o modo privado: no se guarda y no se rompe nada */ }
}

const almacenLocal = (): Almacen | undefined => (typeof localStorage === 'undefined' ? undefined : localStorage)

/** Guardados (en esta versión viven en `localStorage` del dispositivo). */
export const guardados = {
  ids: (a: Almacen | undefined = almacenLocal()) => leerLista(CLAVE_GUARDADOS, a),
  esta: (id: number | string, a: Almacen | undefined = almacenLocal()) => leerLista(CLAVE_GUARDADOS, a).includes(String(id)),
  alternar(id: number | string, a: Almacen | undefined = almacenLocal()): boolean {
    const clave = String(id)
    const actual = leerLista(CLAVE_GUARDADOS, a)
    const queda = !actual.includes(clave)
    escribirLista(CLAVE_GUARDADOS, queda ? [...actual, clave] : actual.filter((x) => x !== clave), a)
    return queda
  },
}

/** Tiendas que la persona sigue (también en `localStorage` mientras no exista la cuenta de seguidores). */
export const seguidas = {
  esta: (slug: string, a: Almacen | undefined = almacenLocal()) => leerLista(CLAVE_SEGUIDAS, a).includes(slug),
  alternar(slug: string, a: Almacen | undefined = almacenLocal()): boolean {
    const actual = leerLista(CLAVE_SEGUIDAS, a)
    const queda = !actual.includes(slug)
    escribirLista(CLAVE_SEGUIDAS, queda ? [...actual, slug] : actual.filter((x) => x !== slug), a)
    return queda
  },
}

/** Resultado de compartir: si se abrió la hoja del sistema, se copió el enlace o no se pudo. */
export type ResultadoCompartir = 'compartido' | 'copiado' | 'cancelado' | 'error'

export async function compartirEnlace(
  datos: { titulo: string; url: string },
  nav: Pick<Navigator, 'share' | 'clipboard'> | undefined = typeof navigator === 'undefined' ? undefined : navigator,
): Promise<ResultadoCompartir> {
  if (nav && typeof nav.share === 'function') {
    try {
      await nav.share({ title: datos.titulo, url: datos.url })
      return 'compartido'
    } catch (err) {
      if ((err as { name?: string } | null)?.name === 'AbortError') return 'cancelado'
    }
  }
  try {
    await nav?.clipboard?.writeText(datos.url)
    return nav?.clipboard ? 'copiado' : 'error'
  } catch {
    return 'error'
  }
}

/** Descripción para SEO: el texto del vendedor recortado y en una línea (Helmet lo escapa al pintarlo). */
export function descripcionSeo(c: Pick<ContenidoPublico, 'intro' | 'titulo'>, max = 160): string {
  const base = (c.intro || c.titulo).replace(/\s+/g, ' ').trim()
  return base.length <= max ? base : `${base.slice(0, max - 1).trimEnd()}…`
}

/** Dentro de `<script>` el texto del vendedor no puede cerrar la etiqueta: se escapa `<` (y los separadores de línea). */
export function jsonSeguro(valor: unknown): string {
  const barra = String.fromCodePoint(92)
  return JSON.stringify(valor)
    .replaceAll('<', `${barra}u003c`)
    .replaceAll(String.fromCodePoint(0x2028), `${barra}u2028`)
    .replaceAll(String.fromCodePoint(0x2029), `${barra}u2029`)
}
