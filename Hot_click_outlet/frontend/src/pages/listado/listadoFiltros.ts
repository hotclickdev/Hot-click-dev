import { SORT_OPTIONS, parseSearchFromSearchParams, sortCatalogo, type FiltroOption } from '@/pages/catalogo/catalogoFiltros'
import { slugDeEnlaceViejo } from '@/pages/catalogo/destinoCatalogo'
import { idMarcaCanonico } from '@/pages/marca/marcaHelpers'
import type { Producto } from '@/types/producto'

/**
 * Listado único de productos («Encontrar»). Todo el estado vive en la URL, así se comparte y «atrás» funciona:
 * `?categoria=<slug>&marcaId=<id>&tienda=<slug>&max=<colones>&sort=<orden>`.
 */
export type FiltrosListado = {
  /** Slug de la categoría ('' = todas). */
  categoria: string
  /** Id de la marca ('' = todas). */
  marcaId: string
  /** Slug de la tienda ('' = todas). */
  tienda: string
  /** Precio máximo en colones (null = sin tope). */
  max: number | null
  orden: string
}

export const FILTROS_LISTADO_VACIOS: FiltrosListado = { categoria: '', marcaId: '', tienda: '', max: null, orden: 'default' }

/** «Según tus gustos» mezcla de todo y tiene su propia pantalla: no se ofrece aquí. */
export const ORDENES_LISTADO: FiltroOption[] = SORT_OPTIONS.filter((o) => o.value !== 'para_vos')

type CategoriaConSlug = { id: number; slug: string; nombreOriginal?: string }

/**
 * Con «Encontrar», `/productos` abre el listado único salvo en la búsqueda por texto, el asistente (`ai=1`) y
 * «según tus gustos»: esas siguen con la pantalla de resultados de siempre.
 */
export function esBusquedaOAsistente(params: URLSearchParams): boolean {
  return parseSearchFromSearchParams(params).trim() !== '' || params.get('ai') === '1' || params.get('sort') === 'para_vos'
}

/** Parámetros que este listado maneja (y quita al cambiar un filtro: la página vuelve a la 1). */
const PARAMS_PROPIOS = ['cat', 'categoria', 'marcaId', 'marcas', 'marcaNombre', 'tienda', 'max', 'sort', 'page']

/** Largo máximo de `?tienda=` que se acepta: el de la columna `empresa.slug`. Más corto, el filtro no encuentra la tienda. */
export const TIENDA_MAX = 100

/** Largo máximo del nombre de tienda que se muestra en el chip. */
export const TIENDA_CHIP_MAX = 60

/** Recorta un texto solo para mostrarlo; el filtro usa siempre el valor completo. */
export function textoDeChip(texto: string): string {
  return texto.length > TIENDA_CHIP_MAX ? `${texto.slice(0, TIENDA_CHIP_MAX - 1).trimEnd()}…` : texto
}

/** Quita caracteres de control, junta espacios y corta a `TIENDA_MAX`. */
export function normalizarTienda(valor: string): string {
  // eslint-disable-next-line no-control-regex
  return valor.replace(/[\u0000-\u001f\u007f]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, TIENDA_MAX).trim()
}

function enteroPositivo(valor: string | null): number | null {
  if (valor === null || !/^\d+$/.test(valor.trim())) return null
  const n = Number(valor)
  return Number.isSafeInteger(n) && n > 0 ? n : null
}

/** Lee los filtros de la URL. La categoría admite el enlace viejo (`?cat=7`, nombre o slug) y se pasa a slug. */
export function filtrosDeUrl(params: URLSearchParams, categorias: readonly CategoriaConSlug[]): FiltrosListado {
  const crudo = params.get('categoria') ?? params.get('cat') ?? ''
  const pedido = params.get('sort')
  const marcaCruda = (params.get('marcaId') ?? params.get('marcas') ?? '').split(',')[0].trim()
  return {
    categoria: slugDeEnlaceViejo(crudo, categorias) ?? '',
    marcaId: idMarcaCanonico(marcaCruda) ?? '',
    tienda: normalizarTienda(params.get('tienda') ?? ''),
    max: enteroPositivo(params.get('max')),
    orden: ORDENES_LISTADO.some((o) => o.value === pedido) ? pedido as string : 'default',
  }
}

/** URL con un filtro cambiado. Conserva el resto de parámetros (utm_*, ref) y vuelve a la página 1. */
export function paramsConFiltro(params: URLSearchParams, cambio: Partial<FiltrosListado>, actuales: FiltrosListado): URLSearchParams {
  const siguiente = { ...actuales, ...cambio }
  const out = new URLSearchParams(params)
  for (const clave of PARAMS_PROPIOS) out.delete(clave)
  if (siguiente.categoria) out.set('categoria', siguiente.categoria)
  if (siguiente.marcaId) out.set('marcaId', siguiente.marcaId)
  if (siguiente.tienda) out.set('tienda', siguiente.tienda)
  if (siguiente.max !== null) out.set('max', String(siguiente.max))
  if (siguiente.orden !== 'default') out.set('sort', siguiente.orden)
  return out
}

/** Filtros que reducen la lista (el orden no cuenta). */
export function hayFiltrosListado(f: FiltrosListado): boolean {
  return f.categoria !== '' || f.marcaId !== '' || f.tienda !== '' || f.max !== null
}

/** Chip que recibe el foco al quitar `quitada`: el siguiente, o el anterior si era el último; `null` si no queda ninguno. */
export function chipTrasQuitar<T extends string>(claves: readonly T[], quitada: T): T | null {
  const i = claves.indexOf(quitada)
  return claves[i + 1] ?? claves[i - 1] ?? null
}

/** Filtra (marca, tienda, precio máximo) y ordena. La categoría ya la filtra el servidor. */
export function aplicarFiltrosListado(productos: readonly Producto[], f: FiltrosListado): Producto[] {
  const lista = productos.filter((p) => {
    if (f.marcaId && String(p.marcaId ?? '') !== f.marcaId) return false
    if (f.tienda && p.empresaSlug !== f.tienda) return false
    if (f.max !== null && !(p.precio <= f.max)) return false
    return true
  })
  // Orden por defecto: los agotados al final, sin esconderlos.
  if (f.orden === 'default') return lista.sort((a, b) => Number(b.stock > 0) - Number(a.stock > 0))
  return sortCatalogo(lista, f.orden, null, () => 0)
}

export type OpcionFiltro = { valor: string; nombre: string; cantidad: number }

/** Tiendas y marcas que hay en la lista, con cuántos productos tiene cada una (más productos primero). */
export function opcionesDeListado(productos: readonly Producto[]): { tiendas: OpcionFiltro[]; marcas: OpcionFiltro[] } {
  const tiendas = new Map<string, OpcionFiltro>()
  const marcas = new Map<string, OpcionFiltro>()
  const sumar = (mapa: Map<string, OpcionFiltro>, valor: string, nombre: string) => {
    const previo = mapa.get(valor)
    if (previo) previo.cantidad += 1
    else mapa.set(valor, { valor, nombre, cantidad: 1 })
  }
  for (const p of productos) {
    const tienda = p.empresaSlug?.trim()
    const nombreTienda = p.empresaNombre?.trim()
    if (tienda && nombreTienda) sumar(tiendas, tienda, nombreTienda)
    const marca = p.marcaId != null ? String(p.marcaId) : ''
    const nombreMarca = p.marcaNombre?.trim()
    if (marca && nombreMarca) sumar(marcas, marca, nombreMarca)
  }
  const ordenar = (m: Map<string, OpcionFiltro>) =>
    [...m.values()].sort((a, b) => b.cantidad - a.cantidad || a.nombre.localeCompare(b.nombre))
  return { tiendas: ordenar(tiendas), marcas: ordenar(marcas) }
}
