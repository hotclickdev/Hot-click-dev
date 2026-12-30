import type { LineaRequest, PaqueteInventario, PaqueteLinea } from '@/services/inventarioPaqueteService'

/** Estados que entiende el servidor (`PaqueteInventario.ESTADO_*`). */
export type EstadoPaquete = 'ABIERTO' | 'CERRADO' | 'ASIGNADO'

export const FILTROS_ESTADO = ['todos', 'ABIERTO', 'CERRADO', 'ASIGNADO'] as const
export type FiltroEstado = (typeof FILTROS_ESTADO)[number]

export function estadoConocido(estado: string | null | undefined): EstadoPaquete | null {
  const e = (estado ?? '').toUpperCase()
  return e === 'ABIERTO' || e === 'CERRADO' || e === 'ASIGNADO' ? e : null
}

export function filtrarPaquetes(paquetes: PaqueteInventario[], filtro: FiltroEstado): PaqueteInventario[] {
  if (filtro === 'todos') return paquetes
  return paquetes.filter((p) => estadoConocido(p.estado) === filtro)
}

/** Unidades en el paquete: suma del stock de cada línea. El servidor no lo calcula, se deriva del detalle. */
export function stockCalculado(lineas: ReadonlyArray<Pick<PaqueteLinea, 'stock'>> | null | undefined): number {
  if (!lineas) return 0
  return lineas.reduce((suma, l) => suma + (Number.isFinite(l.stock) && l.stock > 0 ? Math.trunc(l.stock) : 0), 0)
}

/** Valor de venta potencial (precio de venta por stock), en colones enteros. */
export function valorVentaCalculado(lineas: ReadonlyArray<Pick<PaqueteLinea, 'stock' | 'precioVenta'>> | null | undefined): number {
  if (!lineas) return 0
  return lineas.reduce((suma, l) => {
    const stock = Number.isFinite(l.stock) && l.stock > 0 ? Math.trunc(l.stock) : 0
    const precio = Number.isFinite(l.precioVenta) && l.precioVenta > 0 ? Math.trunc(l.precioVenta) : 0
    return suma + stock * precio
  }, 0)
}

export function lineasEnConflicto(lineas: ReadonlyArray<Pick<PaqueteLinea, 'estado'>> | null | undefined): number {
  return (lineas ?? []).filter((l) => (l.estado ?? '').toUpperCase() === 'CONFLICTO').length
}

/** Solo un paquete ABIERTO admite líneas; cerrar solo si está abierto; reabrir solo si está cerrado. */
export function accionesPermitidas(estado: string | null | undefined): { editar: boolean; cerrar: boolean; reabrir: boolean } {
  const e = estadoConocido(estado)
  return { editar: e === 'ABIERTO', cerrar: e === 'ABIERTO', reabrir: e === 'CERRADO' }
}

export type FormCrear = { empresaId: string; nombreNegocioTemporal: string; notas: string }
export const CREAR_VACIO: FormCrear = { empresaId: '', nombreNegocioTemporal: '', notas: '' }

export type ErrorCrear = 'destino' | 'empresaId' | 'nombreLargo' | 'notasLargas'

/** Espejo de las reglas del servidor: hace falta empresa o nombre temporal; tope de 200 y 2000 caracteres. */
export function validarCrear(f: FormCrear): ErrorCrear | null {
  const empresa = f.empresaId.trim()
  const nombre = f.nombreNegocioTemporal.trim()
  if (empresa && !/^[1-9]\d{0,17}$/.test(empresa)) return 'empresaId'
  if (!empresa && !nombre) return 'destino'
  if (nombre.length > 200) return 'nombreLargo'
  if (f.notas.length > 2000) return 'notasLargas'
  return null
}

export function cuerpoCrear(f: FormCrear): { empresaId?: number; nombreNegocioTemporal?: string; notas?: string } {
  const empresa = f.empresaId.trim()
  const nombre = f.nombreNegocioTemporal.trim()
  const notas = f.notas.trim()
  return {
    ...(empresa ? { empresaId: Number(empresa) } : {}),
    ...(nombre ? { nombreNegocioTemporal: nombre } : {}),
    ...(notas ? { notas } : {}),
  }
}

export type FormLinea = {
  nombre: string
  barcode: string
  sku: string
  precioCompra: string
  precioVenta: string
  stock: string
}
export const LINEA_VACIA: FormLinea = { nombre: '', barcode: '', sku: '', precioCompra: '0', precioVenta: '1', stock: '0' }

export type ErrorLinea = 'nombre' | 'nombreLargo' | 'precioCompra' | 'precioVenta' | 'stock' | 'barcodeLargo' | 'skuLargo'

const ENTERO = /^\d{1,9}$/

/** Espejo de PaqueteLineaRequest: nombre obligatorio, precioCompra >= 0, precioVenta >= 1, stock >= 0, enteros. */
export function validarLinea(f: FormLinea): ErrorLinea | null {
  const nombre = f.nombre.trim()
  if (!nombre) return 'nombre'
  if (nombre.length > 200) return 'nombreLargo'
  if (f.barcode.trim().length > 50) return 'barcodeLargo'
  if (f.sku.trim().length > 50) return 'skuLargo'
  if (!ENTERO.test(f.precioCompra.trim())) return 'precioCompra'
  if (!ENTERO.test(f.precioVenta.trim()) || Number(f.precioVenta) < 1) return 'precioVenta'
  if (!ENTERO.test(f.stock.trim())) return 'stock'
  return null
}

/**
 * Cuerpo de alta o edición. El PUT del servidor reemplaza la línea entera: marca, categoría e imagen que no viajen
 * quedan en null. Por eso, al editar, se reenvían las de la línea `original` aunque el formulario no las muestre.
 */
export function cuerpoLinea(f: FormLinea, original?: PaqueteLinea | null): LineaRequest {
  const barcode = f.barcode.trim()
  const sku = f.sku.trim()
  return {
    nombre: f.nombre.trim(),
    ...(barcode ? { barcode } : {}),
    ...(sku ? { sku } : {}),
    precioCompra: Number(f.precioCompra),
    precioVenta: Number(f.precioVenta),
    stock: Number(f.stock),
    ...(original?.marcaTexto ? { marcaTexto: original.marcaTexto } : {}),
    ...(original?.categoriaTexto ? { categoriaTexto: original.categoriaTexto } : {}),
    ...(original?.imagenUrl ? { imagenUrl: original.imagenUrl } : {}),
  }
}

export function formDeLinea(l: PaqueteLinea): FormLinea {
  return {
    nombre: l.nombre ?? '',
    barcode: l.barcode ?? '',
    sku: l.sku ?? '',
    precioCompra: String(l.precioCompra ?? 0),
    precioVenta: String(l.precioVenta ?? 1),
    stock: String(l.stock ?? 0),
  }
}

/** Texto de destino: negocio asignado, o el nombre temporal mientras no hay empresa. */
export function destinoPaquete(p: Pick<PaqueteInventario, 'empresaNombre' | 'nombreNegocioTemporal'>): string {
  return (p.empresaNombre ?? '').trim() || (p.nombreNegocioTemporal ?? '').trim()
}

/** Idempotente: arma una lista de paquetes segura aunque el servidor devuelva algo inesperado. */
export function paquetesSeguros(data: unknown): PaqueteInventario[] {
  if (!Array.isArray(data)) return []
  return data.filter((p): p is PaqueteInventario => !!p && typeof p === 'object' && Number.isSafeInteger((p as { id?: unknown }).id))
}
