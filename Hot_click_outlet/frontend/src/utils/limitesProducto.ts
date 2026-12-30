import { formatMiles, formatPrice } from './format'

/** Mismos topes que `LimitesProducto.java`: si cambia uno, cambia el otro. */
export const PRECIO_MAX = 50_000_000
export const STOCK_MAX = 1_000_000

type Valor = string | number | null | undefined

const estaVacio = (valor: Valor) => valor == null || String(valor).trim() === ''

/** Vacío = sin error: si el campo es obligatorio lo exige cada formulario. */
export function errorPrecioProducto(campo: string, valor: Valor): string | null {
  if (estaVacio(valor)) return null
  if (!Number.isInteger(Number(valor))) return `El ${campo} va en colones enteros, sin decimales.`
  if (Number(valor) < 0) return `El ${campo} no puede ser negativo.`
  if (Number(valor) > PRECIO_MAX) return `El ${campo} no puede superar ${formatPrice(PRECIO_MAX)}.`
  return null
}

export function errorStockProducto(valor: Valor): string | null {
  if (estaVacio(valor)) return null
  if (!Number.isInteger(Number(valor))) return 'El stock va en unidades enteras, sin decimales.'
  if (Number(valor) < 0) return 'El stock no puede ser negativo.'
  if (Number(valor) > STOCK_MAX) return `El stock no puede superar ${formatMiles(STOCK_MAX)} de unidades.`
  return null
}

export function errorTopesProducto(form: Readonly<{ precioCompra?: Valor; precioVenta?: Valor; stock?: Valor }>): string | null {
  return errorPrecioProducto('precio de compra', form.precioCompra)
    ?? errorPrecioProducto('precio de venta', form.precioVenta)
    ?? errorStockProducto(form.stock)
}
