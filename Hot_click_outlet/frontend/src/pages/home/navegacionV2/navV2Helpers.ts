import { tieneOfertaActiva } from '@/utils/precioProducto'
import { chipsEntendi, type ChipEntendi, type FiltrosExtra } from '@/pages/catalogo/buscarExplorar'
import type { ContenidoPublico } from '@/services/contenidoPublicoService'
import type { Producto } from '@/types/producto'

/** Pestañas del inicio con la navegación nueva. La activa vive en `?vista=`. */
export const VISTAS_HOME = ['marcas', 'productos', 'explorar'] as const
export type VistaHome = typeof VISTAS_HOME[number]

export function vistaDeUrl(valor: string | null | undefined): VistaHome {
  return (VISTAS_HOME as readonly string[]).includes(valor ?? '') ? valor as VistaHome : 'marcas'
}

/** Composición de la página de Productos: A, B y C se alternan según el número de página. */
export type ModoComposicion = 'A' | 'B' | 'C'
const MODOS: ModoComposicion[] = ['A', 'B', 'C']

/** `pagina` es el índice 0-based de la página visible (la 1 de la URL es la 0). MODO = página % 3. */
export function modoPorPagina(pagina: number): ModoComposicion {
  const n = Number.isFinite(pagina) ? Math.trunc(pagina) : 0
  return MODOS[((n % 3) + 3) % 3]
}

export type TiendaBanner = { nombre: string; slug: string; productos: Producto[] }
export type CategoriaDestacada = { id: string; nombre: string; cantidad: number }

export type Bloque =
  | { tipo: 'producto'; producto: Producto }
  | { tipo: 'grande'; producto: Producto; etiqueta: 'elegido' | 'recomendado' }
  | { tipo: 'tienda'; tienda: TiendaBanner }
  | { tipo: 'contenido'; contenido: ContenidoPublico }
  | { tipo: 'lista'; productos: Producto[] }
  | { tipo: 'categoria'; categoria: CategoriaDestacada }

const PRODUCTOS_LISTA = 3
const PRODUCTOS_EN_BANNER = 3
/** Desde 2 productos ya se arma la composición de la página. */
const MIN_COMPOSICION = 2

/** Banner de la tienda de un producto: su nombre, enlace y hasta 3 de sus productos. `null` si el producto no trae tienda con enlace. */
export function bannerDeTienda(producto: Producto | undefined, todos: Producto[]): TiendaBanner | null {
  const nombre = producto?.empresaNombre?.trim()
  const slug = producto?.empresaSlug?.trim()
  if (!producto || !nombre || !slug) return null
  const propios = todos.filter((p) => p.empresaSlug === slug).slice(0, PRODUCTOS_EN_BANNER)
  return { nombre, slug, productos: propios }
}

export type OpcionesComposicion = {
  /** Todos los productos filtrados: de ahí sale la tienda del banner (modo A). */
  todos?: Producto[]
  /** Contenido a mostrar en el modo B; sin él la fila no aparece. */
  contenido?: ContenidoPublico | null
  /** Categoría a descubrir en el modo C; sin ella el bloque no aparece. */
  categoria?: CategoriaDestacada | null
}

/**
 * Producto para el distintivo «Elegido de la semana» / «Recomendado»: el primero de la página que HotClick marcó como
 * destacado (`destacado` solo lo cambia el ADMIN; el servidor lo borra si lo manda un vendedor). Sin ninguno, no hay
 * distintivo: nunca se le pone a un producto por su posición en la lista. `resto` son los demás, en el mismo orden.
 */
export function separarDestacado(items: Producto[]): { grande: Producto | null; resto: Producto[] } {
  const i = items.findIndex((p) => p.destacado === true)
  if (i < 0) return { grande: null, resto: items }
  return { grande: items[i], resto: [...items.slice(0, i), ...items.slice(i + 1)] }
}

/** Pieza de la composición (todo lo que no es una tarjeta de producto del muro). */
export type Pieza = Exclude<Bloque, { tipo: 'producto' }>

/** Una página de Productos: la fila de composición (hasta dos piezas, una al lado de la otra en PC) y el muro. */
export type PaginaCompuesta = { piezas: Pieza[]; productos: Producto[] }

/**
 * Arma una página de productos como el prototipo «Mixto 4»: arriba, una fila con dos piezas que cambian con el modo,
 * y debajo el muro de productos.
 * A: «Elegido de la semana» + banner de tienda · B: «Detrás del negocio» + lista «Seleccionados para vos» ·
 * C: «Descubrí otra categoría» + «Recomendado».
 * El producto grande de A y C sale de `separarDestacado` (lo marca HotClick); sin destacado, no se muestra.
 * Con un solo producto no hay composición; con pocos, la pieza que no tiene datos simplemente no sale (D-04).
 */
export function componerPagina(items: Producto[], modo: ModoComposicion, opc: OpcionesComposicion = {}): PaginaCompuesta {
  if (items.length < MIN_COMPOSICION) return { piezas: [], productos: items }
  const piezas: Pieza[] = []
  const { grande, resto } = separarDestacado(items)
  if (modo === 'A') {
    if (grande) piezas.push({ tipo: 'grande', producto: grande, etiqueta: 'elegido' })
    // La tienda del primer producto del muro que no sea la del elegido (o la del elegido, si es la única).
    const otra = resto.find((p) => p.empresaSlug && p.empresaSlug !== grande?.empresaSlug) ?? resto[0] ?? grande ?? undefined
    const tienda = bannerDeTienda(otra, opc.todos ?? items)
    if (tienda) piezas.push({ tipo: 'tienda', tienda })
    return { piezas, productos: resto }
  }
  if (modo === 'B') {
    if (opc.contenido) piezas.push({ tipo: 'contenido', contenido: opc.contenido })
    // La lista se queda con lo que haya, pero el muro conserva al menos un producto.
    const enLista = Math.min(PRODUCTOS_LISTA, items.length - 1)
    piezas.push({ tipo: 'lista', productos: items.slice(0, enLista) })
    return { piezas, productos: items.slice(enLista) }
  }
  if (opc.categoria) piezas.push({ tipo: 'categoria', categoria: opc.categoria })
  if (grande) piezas.push({ tipo: 'grande', producto: grande, etiqueta: 'recomendado' })
  return { piezas, productos: resto }
}

/**
 * Muro en cascada del celular (D-04): dos columnas que corren de arriba abajo con tarjetas de alto distinto.
 * Devuelve, por tarjeta, si va con la foto alta. El patrón (normal, alta, alta, normal) deja las columnas
 * desparejas desde el principio, que es lo que se ve como cascada.
 */
export function fotoAltaEnMuro(indice: number): boolean {
  const pos = ((Math.trunc(indice) % 4) + 4) % 4
  return pos === 1 || pos === 2
}

/** Topes redondos posibles para el filtro simple de precio. */
const TOPES_PRECIO = [5000, 10000, 15000, 20000, 30000, 50000, 100000]
const MAX_TOPES = 3
/**
 * Topes de precio para el filtro simple del celular («Hasta ₡…»): solo los que dejan algo adentro y algo afuera
 * del catálogo, y como mucho tres (los más bajos).
 */
export function topesPrecioSimples(precios: number[]): number[] {
  const validos = precios.filter((p) => Number.isFinite(p) && p > 0)
  if (validos.length === 0) return []
  const min = Math.min(...validos)
  const max = Math.max(...validos)
  return TOPES_PRECIO.filter((tope) => tope >= min && tope < max).slice(0, MAX_TOPES)
}

export type CategoriaConFoto = { id: string; nombre: string; foto: string | null }

/** Para el filtro simple: cada categoría con la foto del primer producto suyo que tenga foto (o sin foto, solo texto). */
export function categoriasConFoto(
  categorias: { id?: string | number; nombre?: string; nombreCategoria?: string }[],
  productos: Producto[],
  foto: (p: Producto) => string | null,
): CategoriaConFoto[] {
  return categorias.flatMap((c) => {
    const nombre = (c.nombreCategoria ?? c.nombre ?? '').trim()
    if (c.id === undefined || nombre === '') return []
    const id = String(c.id)
    const conFoto = productos.find((p) => String(p.categoriaId ?? p.categoria?.id ?? '') === id && foto(p))
    return [{ id, nombre, foto: conFoto ? foto(conFoto) : null }]
  })
}

/** Una categoría raíz distinta de la activa para descubrir, rotando según la página. */
export function elegirCategoriaDestacada(
  categorias: { id?: string | number; nombre?: string; nombreCategoria?: string; padreId?: unknown }[],
  conteo: Record<string, number>,
  activa: string,
  pagina: number,
): CategoriaDestacada | null {
  const candidatas = categorias
    .filter((c) => c.id !== undefined && !c.padreId && String(c.id) !== activa && (conteo[String(c.id)] ?? 0) > 0)
    .map((c) => ({ id: String(c.id), nombre: (c.nombreCategoria ?? c.nombre ?? '').trim(), cantidad: conteo[String(c.id)] ?? 0 }))
    .filter((c) => c.nombre !== '')
  if (candidatas.length === 0) return null
  return candidatas[Math.abs(Math.trunc(pagina)) % candidatas.length]
}

/** Contenido para la fila del modo B: rota por página. */
export function elegirContenido(items: ContenidoPublico[], pagina: number): ContenidoPublico | null {
  return items.length === 0 ? null : items[Math.abs(Math.trunc(pagina)) % items.length]
}

/**
 * Intereses para filtrar «Detrás de cada negocio» (D-03): las categorías de negocio que tienen contenido publicado,
 * sin repetir (sin distinguir mayúsculas) y en orden alfabético. Solo se ofrecen los que traen algo.
 */
export function interesesDeContenido(items: ContenidoPublico[]): string[] {
  const vistos = new Map<string, string>()
  for (const c of items) {
    const nombre = c.tienda.categoriaNegocio?.trim()
    if (nombre && !vistos.has(nombre.toLocaleLowerCase('es-CR'))) vistos.set(nombre.toLocaleLowerCase('es-CR'), nombre)
  }
  return [...vistos.values()].sort((a, b) => a.localeCompare(b, 'es-CR'))
}

export const MAX_FILA = 8

export function ofertasDeLaSemana(productos: Producto[], max = MAX_FILA): Producto[] {
  return productos.filter((p) => tieneOfertaActiva(p)).slice(0, max)
}

/** «Las favoritas»: los productos que HotClick destaca. */
export function favoritas(productos: Producto[], excluir: Set<unknown> = new Set(), max = MAX_FILA): Producto[] {
  return productos.filter((p) => p.destacado && !excluir.has(p.id)).slice(0, max)
}

export type EstadoFiltros = {
  search: string
  categoriaNombre: string | null
  priceMin: string
  priceMax: string
  extras: FiltrosExtra
  marcas: { id: string; nombre: string }[]
}

/**
 * Filtros activos como chips que se quitan con «×». La búsqueda queda fuera (ya está en el buscador)
 * y «Solo con stock» tampoco: es el valor de partida del catálogo y llenaría la fila sin que la persona lo haya elegido.
 */
export function filtrosActivos(e: EstadoFiltros): ChipEntendi[] {
  return chipsEntendi({
    search: '', categoriaNombre: e.categoriaNombre, priceMin: e.priceMin, priceMax: e.priceMax,
    extra: e.extras, marcas: e.marcas, soloConStock: false,
  })
}

export type AccionesQuitar = {
  setCategory: (v: string) => void
  setPrice: (min: string, max: string) => void
  quitarTienda: (nombre: string) => void
  quitarPedido: () => void
  quitarRetiro: () => void
  quitarMarca: (id: string) => void
}

/** Qué hace el «×» de cada chip. */
export function quitarFiltro(chip: ChipEntendi, a: AccionesQuitar): void {
  switch (chip.tipo) {
    case 'categoria': a.setCategory(''); break
    case 'precio': a.setPrice('', ''); break
    case 'tienda': a.quitarTienda(chip.valor); break
    case 'pedido': a.quitarPedido(); break
    case 'retiro': a.quitarRetiro(); break
    case 'marca': a.quitarMarca(chip.valor); break
    default: break
  }
}

export type PiezaMuro = { tipo: 'producto'; producto: Producto } | { tipo: 'contenido'; contenido: ContenidoPublico }

/** Muro «Para vos»: dos productos, un contenido, y así. Si falta uno de los dos, sigue con el otro. */
export function mezclarMuro(productos: Producto[], contenidos: ContenidoPublico[], max = 18): PiezaMuro[] {
  const salida: PiezaMuro[] = []
  let i = 0
  let j = 0
  while (salida.length < max && (i < productos.length || j < contenidos.length)) {
    for (let k = 0; k < 2 && i < productos.length && salida.length < max; k += 1) salida.push({ tipo: 'producto', producto: productos[i++] })
    if (j < contenidos.length && salida.length < max) salida.push({ tipo: 'contenido', contenido: contenidos[j++] })
  }
  return salida
}

/** Ruta de cada pestaña: Marcas es el inicio de siempre (sin parámetro); las otras llevan `?vista=`. */
export function rutaDeVista(vista: VistaHome): string {
  return vista === 'marcas' ? '/' : `/?vista=${vista}`
}
