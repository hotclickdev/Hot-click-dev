import {
  SHIPPING_COSTS,
  bodegaRetiroDePaquete,
  metodosEnvioSegunDestino,
  opcionesEnvioDestino,
  paquetesDesdeItems,
  type ItemCheckout,
  type OpcionEnvio,
  type PaqueteCheckout,
} from '@/pages/checkout/checkoutHelpers'

/** Datos del producto del encargo que decide la entrega (los mismos que usa el checkout del carrito). */
export type ProductoEnvioEncargo = Pick<
  ItemCheckout,
  'id' | 'bodegaId' | 'bodegaPermiteRetiro' | 'bodegaNombre' | 'bodegaDireccion' | 'bodegaTelefono' | 'empresaId' | 'empresaNombre'
>

/** Entrega que eligió el comprador en la pantalla del encargo. */
export type EntregaEncargo = {
  metodoEnvio: string
  /** Dirección compuesta (señas, distrito, cantón, provincia). */
  direccion: string
  provincia: string
  canton: string
  /** Encomienda preferida (solo con ENCOMIENDA_PROPIA). */
  encomienda: string
}

/** Cuerpo de POST /public/encargos/{token}/checkout. */
export type CheckoutEncargoBody = {
  metodoEnvio: string
  provider: 'ONVO'
  direccionEntrega?: string
  provincia?: string
  canton?: string
  notas?: string
}

export const RETIRO = 'RETIRO_EN_TIENDA'
export const ENCOMIENDA = 'ENCOMIENDA_PROPIA'
/** Método por defecto, igual que el checkout del carrito. */
export const METODO_INICIAL = 'ENVIO_NORMAL_GAM'

/**
 * El encargo como un paquete de una línea (el producto a precio cotizado), con la bodega del producto.
 * Sin producto (no cargó) queda sin bodega y, por lo tanto, sin retiro: solo se ofrece envío.
 */
export function paqueteDelEncargo(precioCotizado: number, producto: ProductoEnvioEncargo | null): PaqueteCheckout {
  const item: ItemCheckout = { ...(producto ?? {}), cantidad: 1, precio: precioCotizado, precioVenta: precioCotizado }
  return paquetesDesdeItems([item])[0]
}

/** Las mismas opciones que el checkout del carrito; retiro solo si la bodega del negocio lo permite. */
export function opcionesEntregaEncargo(paquete: PaqueteCheckout, destinoGAM: boolean, pendiente: boolean): OpcionEnvio[] {
  return opcionesEnvioDestino(bodegaRetiroDePaquete(paquete), destinoGAM, pendiente)
}

/** Método vigente según el destino (normal GAM / fuera de GAM, rápido solo en GAM); si ya no aplica, el primero. */
export function metodoVigenteEncargo(base: string, opciones: OpcionEnvio[], destinoGAM: boolean, pendiente: boolean): string {
  const segunDestino = metodosEnvioSegunDestino({ encargo: base }, destinoGAM, pendiente).encargo
  return opciones.some((o) => o.value === segunDestino) ? segunDestino : opciones[0]?.value ?? METODO_INICIAL
}

export function requiereDireccionEncargo(metodo: string): boolean {
  return metodo !== RETIRO
}

/** Mismo monto que suma el checkout del carrito (SHIPPING_COSTS, actualizado con los montos del ADMIN). */
export function costoEnvioEncargo(metodo: string): number {
  return SHIPPING_COSTS[metodo] ?? 0
}

/** Total en colones enteros: precio cotizado + envío elegido. */
export function totalEncargo(precio: number, metodo: string): number {
  return Math.round(precio) + costoEnvioEncargo(metodo)
}

/** True si falta destino o señas para un envío. */
export function faltaDireccionEncargo(entrega: EntregaEncargo): boolean {
  if (!requiereDireccionEncargo(entrega.metodoEnvio)) return false
  return !entrega.provincia.trim() || !entrega.canton.trim() || !entrega.direccion.trim()
}

/** Lo que se manda al checkout del encargo: método elegido y, si hay envío, dirección y destino. */
export function payloadCheckoutEncargo(entrega: EntregaEncargo): CheckoutEncargoBody {
  const body: CheckoutEncargoBody = { metodoEnvio: entrega.metodoEnvio, provider: 'ONVO' }
  if (requiereDireccionEncargo(entrega.metodoEnvio)) {
    body.direccionEntrega = entrega.direccion.trim().slice(0, 500)
    body.provincia = entrega.provincia.trim()
    body.canton = entrega.canton.trim()
  }
  const encomienda = entrega.metodoEnvio === ENCOMIENDA ? entrega.encomienda.trim() : ''
  if (encomienda) body.notas = `Encomienda: ${encomienda}`.slice(0, 500)
  return body
}
