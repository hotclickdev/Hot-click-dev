import api from '@/services/api'
import { categoriaService } from '@/services/orderService'
import { denormalizeProduct } from '@/services/productService'
import { listaCategoriasVendedor, nombreCategoriaVendedor } from '@/prototipo/compartido/categoriaVendedor'
import { STOCK_MINIMO_ALTA } from '@/prototipo/compartido/catalogoVendedorApi'
import type { ProductoBackend } from '@/types/producto'
import type { ApiImportacion, FilaBulk, ProductoCatalogo } from './lotes'
import type { CategoriaOpcion, ProductoImportado } from './tipos'

/** 200 altas con moderación y bloqueo por fila pueden pasar de los 15 s que usa el resto de la app. */
const TIMEOUT_BULK_MS = 120_000
const MAX_PAGINAS = 500

export function cuerpoBulk(p: ProductoImportado, visible: boolean) {
  return {
    ...denormalizeProduct({
      nombre: p.nombre,
      descripcion: p.descripcion,
      precioCompra: 0,
      precioVenta: p.precio,
      stock: p.stock,
      categoriaId: p.categoriaId,
      sku: p.sku,
      barcode: p.barcode,
    }),
    visibleCatalogo: visible,
    stockMinimo: STOCK_MINIMO_ALTA,
  }
}

type PaginaProductos = {
  content?: ProductoBackend[]
  totalPages?: number
  totalElements?: number
  page?: { totalPages?: number; totalElements?: number }
}

async function leerCatalogo(): Promise<ProductoCatalogo[]> {
  const porId = new Map<number, ProductoCatalogo>()
  let total = 0
  for (let page = 0; page < MAX_PAGINAS; page++) {
    // `_`: el service worker guarda GET /api/productos y, con la red lenta, devolvería un catálogo viejo.
    const { data } = await api.get<PaginaProductos>('/productos/admin/todos', { params: { page, size: 200, _: Date.now() } })
    if (!Array.isArray(data?.content)) throw new Error('Respuesta de catálogo inesperada')
    for (const p of data.content) {
      const id = Number(p.id)
      porId.set(id, { id, nombre: p.nombreProducto ?? p.nombre ?? '', precio: Number(p.precioVenta ?? p.precio ?? 0), barcode: p.barcode ?? '' })
    }
    total = data.totalElements ?? data.page?.totalElements ?? porId.size
    if (page + 1 >= (data.totalPages ?? data.page?.totalPages ?? 1)) break
  }
  // El listado no tiene orden fijo: si una página se saltó un producto, mejor no decidir con datos incompletos.
  if (porId.size < total) throw new Error('Catálogo incompleto')
  return [...porId.values()]
}

export function crearApiImportacion(visible: boolean): ApiImportacion {
  return {
    leerCatalogo,
    enviar: async (productos) => {
      const res = await api.post<{ ok?: number; errors?: number; omitidos?: number; total?: number; filas?: FilaBulk[] }>(
        '/productos/bulk',
        productos.map((p) => cuerpoBulk(p, visible)),
        { timeout: TIMEOUT_BULK_MS },
      )
      // El interceptor deja en `data` los conteos y el texto del servidor en `mensajeServidor`.
      const mensaje = (res as { mensajeServidor?: string }).mensajeServidor ?? ''
      const { omitidos, total, filas } = res.data ?? {}
      return {
        ok: Number(res.data?.ok ?? 0),
        errores: Number(res.data?.errors ?? 0),
        mensaje,
        ...(omitidos === undefined ? {} : { omitidos: Number(omitidos) }),
        ...(total === undefined ? {} : { total: Number(total) }),
        ...(Array.isArray(filas) ? { filas } : {}),
      }
    },
  }
}

export async function cargarCategorias(): Promise<CategoriaOpcion[]> {
  const { data } = await categoriaService.getAll()
  return listaCategoriasVendedor(data).map((c) => ({ id: Number(c.id), nombre: nombreCategoriaVendedor(c) }))
}
