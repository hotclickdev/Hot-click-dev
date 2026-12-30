import { productService, denormalizeProduct, normalizeProduct } from '@/services/productService'
import type { Producto } from '@/types/producto'
import type { ClaveAlta } from '@/utils/claveAlta'
import type { ProductoEmprendedor } from '@/prototipo/emprendedor/types'
import type { ProductoMock } from '@/prototipo/compartido/mock'
import {
  MODO_PRECIO_PERSONALIZADO_FASE1,
  PRECIO_VENTA_PLACEHOLDER_COTIZACION,
} from './personalizadoProductoHelpers'

export type DatosProductoVendedor = {
  nombre: string
  precioCompra: string
  precioVenta: string
  descripcion: string
  stock: string
  categoria: string
  categoriaId?: string
  estado?: 'Publicado' | 'Pausado'
  esPersonalizado?: boolean
  modoPrecioPersonalizado?: 'FIJO' | 'RANGO' | 'COTIZACION'
  precioPersonalizadoMin?: string
  precioPersonalizadoMax?: string
  instruccionesPersonalizacion?: string
  imagenUrl?: string
  /** Bodega donde queda el stock; vacío = la principal del negocio (el servidor la valida contra el negocio). */
  bodegaId?: string
}

function listaDesdeRespuesta(data: Producto[] | { content: Producto[] }): Producto[] {
  return Array.isArray(data) ? data : data.content
}

export const SIN_CATEGORIA = 'Sin categoría'

/** La categoría que eligió el vendedor, tal cual; nunca un valor por defecto inventado (NP-10). */
export function mapCategoria(nombre: string | undefined | null): ProductoEmprendedor['categoria'] {
  const n = (nombre ?? '').trim()
  return n || SIN_CATEGORIA
}

type DatosOcultos = { ocultaCostos?: boolean; ocultaExistencias?: boolean; ocultaBodega?: boolean }

/**
 * Anota lo que el servidor no envió (el dueño no se lo muestra a este miembro del equipo). Acepta el producto ya
 * normalizado: la ausencia de costo la marca `normalizeProduct` antes de rellenar con 0.
 */
export function normalizarProductoVendedor(crudo: Producto): Producto | null | undefined {
  const normal = normalizeProduct(crudo)
  if (!normal) return normal
  const marcas: DatosOcultos = {
    ocultaExistencias: !('stockActual' in crudo),
    ocultaBodega: !('bodega' in crudo),
  }
  return { ...normal, ...marcas }
}

/** Producto de API → fila Figma Emprendedor. */
export function aProductoEmprendedor(p: Producto): ProductoEmprendedor {
  return {
    id: String(p.id ?? ''),
    nombre: p.nombre ?? 'Producto',
    categoria: mapCategoria(p.categoriaNombre),
    precio: Number(p.precio ?? 0),
    precioCompra: Number(p.precioCompra ?? 0),
    estado: p.visibleCatalogo === false ? 'Pausado' : 'Publicado',
    stock: Number(p.stock ?? 0),
    recienAgregado: false,
    descripcion: p.descripcion ?? '',
    imagenUrl: p.imagenUrl || undefined,
    categoriaId: p.categoriaId != null && p.categoriaId !== '' ? String(p.categoriaId) : '',
    esPersonalizado: p.esPersonalizado === true,
    modoPrecioPersonalizado: p.modoPrecioPersonalizado ?? undefined,
    precioPersonalizadoMin: p.precioPersonalizadoMin ?? undefined,
    precioPersonalizadoMax: p.precioPersonalizadoMax ?? undefined,
    instruccionesPersonalizacion: p.instruccionesPersonalizacion ?? undefined,
    bodegaId: p.bodegaId ? String(p.bodegaId) : undefined,
    bodegaNombre: p.bodegaNombre || undefined,
    ocultaCostos: (p as DatosOcultos).ocultaCostos === true,
    ocultaExistencias: (p as DatosOcultos).ocultaExistencias === true,
    ocultaBodega: (p as DatosOcultos).ocultaBodega === true,
  }
}

/** Misma fila para PYME / Negocio Plus. */
export function aProductoSeller(p: Producto): ProductoMock {
  const e = aProductoEmprendedor(p)
  return {
    id: e.id,
    nombre: e.nombre,
    categoria: e.categoria,
    precio: e.precio,
    precioCompra: e.precioCompra,
    stock: e.stock,
    estado: e.estado,
    reciente: e.recienAgregado,
    descripcion: e.descripcion,
    imagenUrl: e.imagenUrl,
    categoriaId: e.categoriaId,
    esPersonalizado: e.esPersonalizado,
    modoPrecioPersonalizado: e.modoPrecioPersonalizado,
    precioPersonalizadoMin: e.precioPersonalizadoMin,
    precioPersonalizadoMax: e.precioPersonalizadoMax,
    instruccionesPersonalizacion: e.instruccionesPersonalizacion,
  }
}

export async function cargarProductosVendedor(): Promise<Producto[]> {
  const res = await productService.adminGetAll(0, 100)
  const crudos = listaDesdeRespuesta(res.data as Producto[] | { content: Producto[] })
  return crudos
    .map((item) => normalizarProductoVendedor(item))
    .filter((item): item is Producto => Boolean(item))
}

function stockAlPublicar(stock: string): string {
  return Number(stock) >= 1 ? stock : '1'
}

function precioVentaPayload(
  personalizado: boolean,
  modo: 'FIJO' | 'RANGO' | 'COTIZACION',
  datos: DatosProductoVendedor,
): string {
  if (!personalizado || modo === 'FIJO') return datos.precioVenta
  if (modo === 'RANGO' && Number(datos.precioPersonalizadoMin) >= 1) {
    return String(datos.precioPersonalizadoMin)
  }
  return PRECIO_VENTA_PLACEHOLDER_COTIZACION
}

export function cuerpoProductoVendedor(datos: DatosProductoVendedor) {
  const personalizado = datos.esPersonalizado === true
  const modo = personalizado
    ? (datos.modoPrecioPersonalizado ?? MODO_PRECIO_PERSONALIZADO_FASE1)
    : MODO_PRECIO_PERSONALIZADO_FASE1
  return {
    ...denormalizeProduct({
      nombre: datos.nombre.trim(),
      descripcion: datos.descripcion,
      precioCompra: personalizado && modo !== 'FIJO' ? '0' : datos.precioCompra,
      precioVenta: precioVentaPayload(personalizado, modo, datos),
      stock: stockAlPublicar(datos.stock),
      categoriaId: datos.categoriaId || undefined,
      esPersonalizado: personalizado,
      modoPrecioPersonalizado: personalizado ? modo : datos.modoPrecioPersonalizado,
      precioPersonalizadoMin: personalizado && modo === 'RANGO' ? datos.precioPersonalizadoMin : undefined,
      precioPersonalizadoMax: personalizado && modo === 'RANGO' ? datos.precioPersonalizadoMax : undefined,
      instruccionesPersonalizacion: datos.instruccionesPersonalizacion,
      imagenUrl: datos.imagenUrl ?? '',
      bodegaId: datos.bodegaId ?? '',
    }),
    visibleCatalogo: datos.estado !== 'Pausado',
    tags: datos.categoria || null,
  }
}

export type ResultadoPublicacion = Readonly<{
  /** false = quedó guardado pero pausado (negocio sin aprobar o falta la ubicación de despacho). */
  visible: boolean
  /** Mensaje del servidor con el motivo cuando quedó pausado. */
  mensaje: string
}>

/** Lee la respuesta del alta: si el servidor lo dejó pausado, lo decimos en vez de afirmar que está publicado. */
export function resultadoPublicacion(respuesta: unknown): ResultadoPublicacion {
  // El interceptor de axios ya desenvolvió el producto en `data` y dejó el texto del servidor en `mensajeServidor`.
  const r = respuesta as { data?: { visibleCatalogo?: unknown }; mensajeServidor?: unknown } | null
  const mensaje = typeof r?.mensajeServidor === 'string' ? r.mensajeServidor : ''
  return { visible: r?.data?.visibleCatalogo !== false, mensaje }
}

/**
 * H-66: el servidor pone `stockMinimo = 5` si no viene; con un stock inicial chico el producto
 * nacía «bajo en stock». En el alta mandamos 1. La edición no lo toca (respeta lo que ya tenga).
 */
export const STOCK_MINIMO_ALTA = 1

export function cuerpoAltaProductoVendedor(datos: DatosProductoVendedor) {
  return { ...cuerpoProductoVendedor(datos), stockMinimo: STOCK_MINIMO_ALTA }
}

/** `claveAlta`: una por formulario abierto, para que un envío repetido no cree otro producto (N-032). */
export async function publicarProductoVendedor(
  datos: DatosProductoVendedor,
  claveAlta: ClaveAlta,
): Promise<ResultadoPublicacion> {
  const cuerpo = cuerpoAltaProductoVendedor(datos)
  return resultadoPublicacion(await productService.create(cuerpo, claveAlta.configPara(cuerpo)))
}

/**
 * Cuerpo de la EDICIÓN. El servidor solo toca el stock si llega `stockBase` (el stock con que se abrió el
 * formulario) y aplica `stockActual - stockBase` como ajuste relativo. Por eso:
 * - con stock visible (no personalizado) mandamos el stock tal cual lo escribió el negocio (0 se conserva, sin
 *   pasarlo por `stockAlPublicar`) y el stock cargado como `stockBase`;
 * - en personalizados (stock oculto) o sin stock cargado/valor válido no mandamos `stockBase`: la edición no toca el stock.
 */
export function cuerpoEdicionProductoVendedor(datos: DatosProductoVendedor, stockCargado?: number | null) {
  const cuerpo = cuerpoProductoVendedor(datos)
  const nuevo = datos.stock.trim() === '' ? Number.NaN : Number(datos.stock)
  const puedeAjustar =
    datos.esPersonalizado !== true &&
    stockCargado != null &&
    Number.isFinite(Number(stockCargado)) &&
    Number.isInteger(nuevo) &&
    nuevo >= 0
  if (!puedeAjustar) return cuerpo
  return { ...cuerpo, stockActual: nuevo, stockBase: Math.max(0, Math.trunc(Number(stockCargado))) }
}

/** `stockCargado`: el stock que trajo el servidor al abrir el formulario (base del ajuste relativo). */
export async function guardarProductoVendedor(id: string, datos: DatosProductoVendedor, stockCargado?: number | null) {
  await productService.update(id, cuerpoEdicionProductoVendedor(datos, stockCargado))
}

export async function borrarProductoVendedor(id: string) {
  await productService.delete(id)
}

export function mensajeErrorProducto(err: unknown, respaldo: string): string {
  if (err instanceof Error && !('response' in err) && err.message.trim()) return err.message
  if (!err || typeof err !== 'object' || !('response' in err)) return respaldo
  const data = (err as { response?: { data?: { message?: string } | string } }).response?.data
  if (typeof data === 'string' && data.trim()) return data
  if (data && typeof data === 'object' && data.message) return data.message
  return respaldo
}
