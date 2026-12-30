import type { PasoFormulario } from './formularioPorPasosHelpers'
import { idCategoriaValido } from './categoriaVendedor'
import { errorPrecioProducto, errorStockProducto } from '@/utils/limitesProducto'
import {
  type ModoPrecioPersonalizado,
  errorCatalogoProducto,
  errorPreciosPersonalizado,
} from './personalizadoProductoHelpers'

export const PASOS_PRODUCTO_CATALOGO: readonly PasoFormulario[] = [
  { id: 'foto', titulo: 'Foto del producto', opcional: true },
  { id: 'identidad', titulo: 'Nombre y categoría' },
  { id: 'precios', titulo: 'Precios' },
  { id: 'detalle', titulo: 'Descripción y stock' },
]

export const PASOS_PRODUCTO_PERSONALIZADO: readonly PasoFormulario[] = [
  { id: 'foto', titulo: 'Foto del producto', opcional: true },
  { id: 'identidad', titulo: 'Nombre y categoría' },
  { id: 'cobro', titulo: 'Forma de cobro' },
  { id: 'detalle', titulo: 'Detalles para el cliente' },
]

export const PASOS_PRODUCTO_EDITAR_CATALOGO: readonly PasoFormulario[] = [
  ...PASOS_PRODUCTO_CATALOGO,
  { id: 'estado', titulo: 'Estado de publicación' },
]

export const PASOS_PRODUCTO_EDITAR_PERSONALIZADO: readonly PasoFormulario[] = [
  ...PASOS_PRODUCTO_PERSONALIZADO,
  { id: 'estado', titulo: 'Estado de publicación' },
]

export type DatosPasoProducto = Readonly<{
  personalizado: boolean
  nombre: string
  categoriaId: string
  compra: string
  venta: string
  stock: string
  descripcion: string
  instrucciones: string
  modoPrecio: ModoPrecioPersonalizado
  precioMin: string
  precioMax: string
}>

export function pasosProducto(personalizado: boolean, editar: boolean): readonly PasoFormulario[] {
  if (editar) {
    return personalizado ? PASOS_PRODUCTO_EDITAR_PERSONALIZADO : PASOS_PRODUCTO_EDITAR_CATALOGO
  }
  return personalizado ? PASOS_PRODUCTO_PERSONALIZADO : PASOS_PRODUCTO_CATALOGO
}

/** Validación por índice de paso (null = ok). */
export function validarPasoProducto(paso: number, datos: DatosPasoProducto, editar: boolean): string | null {
  const lista = pasosProducto(datos.personalizado, editar)
  const id = lista[paso]?.id
  if (!id) return null
  if (id === 'identidad') return validarIdentidad(datos)
  if (id === 'precios') return errorCatalogoProducto(false, datos.venta, '1') ?? errorCompraVenta(datos)
  if (id === 'cobro') {
    return errorPreciosPersonalizado(true, datos.modoPrecio, datos.venta, datos.precioMin, datos.precioMax)
      ?? errorTopesCobro(datos)
  }
  if (id === 'detalle') return validarDetalle(datos, editar)
  return null
}

function validarIdentidad(datos: DatosPasoProducto): string | null {
  if (!datos.nombre.trim()) return 'Escribí el nombre del producto.'
  if (!idCategoriaValido(datos.categoriaId)) return 'Seleccioná una categoría.'
  return null
}

function validarDetalle(datos: DatosPasoProducto, editar: boolean): string | null {
  if (datos.personalizado) return null
  if (editar) {
    if (datos.stock.trim() === '') return 'Indicá el stock (podés usar 0 si está agotado).'
    return errorStockProducto(datos.stock)
  }
  return errorCatalogoProducto(false, '1', datos.stock) ?? errorStockProducto(datos.stock)
}

function errorCompraVenta(datos: DatosPasoProducto): string | null {
  return errorPrecioProducto('precio de compra', datos.compra) ?? errorPrecioProducto('precio de venta', datos.venta)
}

/** Solo los campos que el modo de cobro muestra y envía. */
function errorTopesCobro(datos: DatosPasoProducto): string | null {
  if (datos.modoPrecio === 'FIJO') return errorCompraVenta(datos)
  if (datos.modoPrecio === 'RANGO') {
    return errorPrecioProducto('precio mínimo', datos.precioMin) ?? errorPrecioProducto('precio máximo', datos.precioMax)
  }
  return null
}
