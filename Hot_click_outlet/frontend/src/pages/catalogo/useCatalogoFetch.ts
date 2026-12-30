import { useState, useEffect, useCallback, useRef } from 'react'
import { productService, normalizeProduct } from '@/services/productService'
import { marcaService } from '@/services/marcaService'
import { colapsarGruposVariante } from './catalogoHelpers'
import type { Producto, ProductoBackend } from '@/types/producto'
import type { CatalogCategoria, CatalogMarca } from './catalogoTipos'

/** Tope del backend (MAX_PAGE_SIZE_PUBLIC) por request. */
export const CATALOGO_LOTE = 50
/** Techo de seguridad: 40 lotes = 2000 productos. */
export const CATALOGO_MAX_LOTES = 40

/** Máximo de requests de lotes en vuelo a la vez. */
export const CATALOGO_CONCURRENCIA = 4

/** Reintentos de un lote fallido, además del intento original. */
export const MAX_REINTENTOS_LOTE = 2

/** Espera corta antes de cada reintento del lote. */
export const ESPERA_REINTENTO_MS = 300

/** Fallos pasajeros que valen reintento: tope de tráfico o gateway caído. Un 404/500 no. */
const ESTADOS_REINTENTABLES = new Set([429, 502, 503, 504])

function statusDe(error: unknown): number | undefined {
  if (!error || typeof error !== 'object' || !('response' in error)) return undefined
  const status = (error as { response?: { status?: unknown } }).response?.status
  return typeof status === 'number' ? status : undefined
}

/** Red caída (sin respuesta) o 429/502/503/504: se reintenta. El resto falla de inmediato. */
function esErrorReintentable(error: unknown): boolean {
  const status = statusDe(error)
  return status === undefined || ESTADOS_REINTENTABLES.has(status)
}

function esperar(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

/** Pide un lote; si falla con un error pasajero lo reintenta solo a él, hasta dos veces. */
async function pedirLoteConReintentos(
  pg: number,
  getPage: (page: number, size: number) => Promise<{ data: unknown }>,
): Promise<{ data: unknown }> {
  for (let intento = 0; ; intento++) {
    try {
      return await getPage(pg, CATALOGO_LOTE)
    } catch (error) {
      if (intento >= MAX_REINTENTOS_LOTE || !esErrorReintentable(error)) throw error
      await esperar(ESPERA_REINTENTO_MS)
    }
  }
}

/** Map async con a lo sumo `limite` tareas en vuelo; conserva el orden de `items`.
 *  Si una tarea falla, las demás dejan de tomar tareas nuevas: el resultado ya falla entero. */
export async function mapConConcurrencia<T, R>(
  items: T[], limite: number, fn: (item: T) => Promise<R>,
): Promise<R[]> {
  const out: R[] = new Array(items.length)
  let next = 0
  let cancelado = false
  const worker = async () => {
    while (next < items.length && !cancelado) {
      const i = next++
      try {
        out[i] = await fn(items[i])
      } catch (error) {
        cancelado = true
        throw error
      }
    }
  }
  await Promise.all(Array.from({ length: Math.min(Math.max(1, limite), items.length) }, worker))
  return out
}

/** Un producto que entró a mitad de carga puede venir repetido en dos lotes: gana el primero. */
function quitarRepetidosPorId(productos: ProductoBackend[]): ProductoBackend[] {
  const vistos = new Set<number>()
  const unicos: ProductoBackend[] = []
  for (const producto of productos) {
    const id = producto?.id
    if (id == null) {
      unicos.push(producto)
      continue
    }
    if (vistos.has(id)) continue
    vistos.add(id)
    unicos.push(producto)
  }
  return unicos
}

/**
 * Trae el catálogo público completo en lotes. Filtros, facetas y conteos se calculan en el
 * cliente: con una sola página (24) /productos?cat=X mostraba 0 aunque la categoría tuviera productos.
 * Un lote que falla una vez se reintenta; si aun así falla, la carga falla entera:
 * nunca se devuelve un catálogo incompleto como si estuviera completo.
 */
export async function cargarCatalogoCompleto(
  getPage: (page: number, size: number) => Promise<{ data: unknown }>,
): Promise<ProductoBackend[]> {
  const primera = await pedirLoteConReintentos(0, getPage)
  const listaPrimera = listaDesdeRespuesta(primera.data)
  const total = (primera.data as PaginaProductos).totalElements
  const lotes = Math.min(CATALOGO_MAX_LOTES, total != null ? Math.ceil(total / CATALOGO_LOTE) : 1)
  const resto = await mapConConcurrencia(
    Array.from({ length: Math.max(0, lotes - 1) }, (_, i) => i + 1),
    CATALOGO_CONCURRENCIA,
    (pg) => pedirLoteConReintentos(pg, getPage),
  )
  return quitarRepetidosPorId([...listaPrimera, ...resto.flatMap((r) => listaDesdeRespuesta(r.data))])
}

type ToastCatalogo = (opts: { message: string; type?: 'success' | 'error' | 'warning' | 'info'; duration?: number }) => void

type PaginaProductos = {
  content?: unknown
  totalElements?: number
  totalPages?: number
}

function listaDesdeRespuesta(data: unknown): ProductoBackend[] {
  const pagina = data as PaginaProductos
  return (pagina.content ?? data ?? []) as ProductoBackend[]
}

/**
 * Fetch de productos, categorías y marcas del catálogo.
 * Carga el catálogo público completo (en lotes) para filtrar en el cliente.
 */
export function useCatalogoFetch(toast: ToastCatalogo) {
  const [products, setProducts] = useState<Producto[]>([])
  const [categories, setCategories] = useState<CatalogCategoria[]>([])
  const [marcas, setMarcas] = useState<CatalogMarca[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState(false)
  const vivo = useRef(true)
  /** Carga de productos en curso: una carga vieja (página cerrada o reintento más nuevo) no toca nada. */
  const cargaActual = useRef(0)
  const categoriasFallaron = useRef(false)
  const marcasFallaron = useRef(false)

  useEffect(() => {
    vivo.current = true
    return () => { vivo.current = false }
  }, [])

  // La página visible no se toca aquí: vive en la URL (useCatalogoFiltros). Orden y filtros
  // se aplican en el cliente, así que cambiar el orden no vuelve a pedir el catálogo.
  // `loading` arranca en true; el reintento lo vuelve a poner antes de llamar.
  const fetchProducts = useCallback(async () => {
    const carga = ++cargaActual.current
    try {
      const todos = await cargarCatalogoCompleto((pg, size) => productService.getAll(pg, size))
      if (!vivo.current || carga !== cargaActual.current) return
      setProducts(colapsarGruposVariante(todos.map(normalizeProduct) as Producto[]))
      setError(false)
    } catch {
      if (!vivo.current || carga !== cargaActual.current) return
      toast({ message: 'Error al cargar productos', type: 'error' })
      setError(true)
      setProducts([])
    } finally {
      if (vivo.current && carga === cargaActual.current) setLoading(false)
    }
  }, [toast])

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect -- carga inicial del catálogo (los setState van después del await)
    void fetchProducts()
  }, [fetchProducts])

  const cargarCategorias = useCallback(async () => {
    categoriasFallaron.current = false
    try {
      const { data } = await productService.getCategories()
      if (!vivo.current) return
      setCategories((data ?? []) as CatalogCategoria[])
    } catch {
      if (!vivo.current) return
      categoriasFallaron.current = true
      toast({ message: 'Error al cargar categorías', type: 'error' })
    }
  }, [toast])

  const cargarMarcas = useCallback(async () => {
    marcasFallaron.current = false
    try {
      const r = await marcaService.getPublicas()
      const data = r.data as { data?: unknown } | undefined
      const ms = data?.data ?? data ?? []
      if (!vivo.current) return
      setMarcas(Array.isArray(ms) ? ms as CatalogMarca[] : [])
    } catch {
      if (!vivo.current) return
      marcasFallaron.current = true
      toast({ message: 'Error al cargar marcas', type: 'error' })
    }
  }, [toast])

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect -- carga inicial de categorías y marcas (los setState van después del await)
    void cargarCategorias()
    void cargarMarcas()
  }, [cargarCategorias, cargarMarcas])

  const retry = useCallback(() => {
    setLoading(true)
    void fetchProducts()
    // Solo se vuelven a pedir las cargas que habían fallado.
    if (categoriasFallaron.current) void cargarCategorias()
    if (marcasFallaron.current) void cargarMarcas()
  }, [fetchProducts, cargarCategorias, cargarMarcas])

  return { products, categories, marcas, loading, error, retry }
}
