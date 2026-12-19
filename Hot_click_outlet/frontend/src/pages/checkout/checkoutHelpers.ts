import { precioUnitarioEfectivo } from '@/utils/precioProducto'
import { isValidEmail } from '@/utils/validators'
import { digitosTelefonoCR, formatTelefonoCR } from '@/utils/telefono'
import { formatPrice } from '@/utils/format'
import { TEXTO_TIEMPO_ENVIO } from '@/config/tiemposEnvio'
import type { Id } from '@/types/api'
import { SOPORTE_WA } from '@/config/soporteTelefono'

export const WHATSAPP = SOPORTE_WA
/**
 * Clave local del paquete cuyos productos no traen bodega. Nunca viaja al backend como bodegaId:
 * el backend resuelve la bodega de origen (P-07) y un id fijo rompía el checkout de tiendas sin bodega 1.
 */
export const PAQUETE_SIN_BODEGA = 'sin-bodega'

/** Id de bodega real (entero > 0) o undefined; nunca un valor por defecto. */
export function bodegaIdReal(id: unknown): number | undefined {
  if (id === null || id === undefined || id === '') return undefined
  const n = Number(id)
  return Number.isInteger(n) && n > 0 ? n : undefined
}

/** Copia el número SINPE (solo dígitos) al portapapeles. */
export async function copiarTexto(texto: string): Promise<boolean> {
  try {
    await navigator.clipboard.writeText(texto)
    return true
  } catch {
    return false
  }
}

/** Copia el destino SINPE de ONVO que publica el backend (nunca un número fijo en el front). */
export function copiarNumeroSinpe(destino: string): Promise<boolean> {
  const digitos = destino.replace(/\D/g, '')
  return digitos ? copiarTexto(digitos) : Promise.resolve(false)
}

/** Destino SINPE formateado para mostrar; vacío si el backend no lo publicó. */
export function destinoSinpeVisible(destino: string | null | undefined): string {
  const d = (destino ?? '').trim()
  return d ? formatTelefonoCR(d.replace(/^\+506/, '')) : ''
}

/** Método de envío cuando el negocio entrega él mismo (ver `Constants.ENVIO_PROPIO_NEGOCIO` del backend). */
export const METODO_ENVIO_PROPIO = 'ENVIO_PROPIO_NEGOCIO'

/** Defaults; `config/montosEnvio` los reemplaza con lo que configuró el ADMIN. */
export const SHIPPING_COSTS: Record<string, number> = {
  RETIRO_EN_TIENDA:       0,
  // ₡2.000 de HotClick; lo que cobre la encomienda lo paga el cliente aparte al retirar.
  ENCOMIENDA_PROPIA:   2000,
  ENVIO_NORMAL_GAM:    4000,
  ENVIO_NORMAL_FUERA_GAM: 5500,
  ENVIO_RAPIDO:        5000,
}

export type ItemCheckout = {
  id?: Id
  cantidad?: number
  nombre?: string
  precio?: number
  precioVenta?: number
  bodegaId?: unknown
  bodegaPermiteRetiro?: boolean
  /** La bodega entrega ella misma (envío propio) y su tarifa por viaje en colones; 0 = gratis. */
  bodegaEnvioPropio?: boolean
  bodegaEnvioPropioTarifa?: number
  /** Bodega pública del producto (incluye si acepta efectivo). */
  bodega?: { aceptaEfectivo?: boolean } | null
  bodegaNombre?: string
  bodegaDireccion?: string
  bodegaTelefono?: string
  empresaId?: number | null
  empresaNombre?: string | null
  personalizacion?: {
    imagenes?: string[]
    notas?: string
    tallaSeleccionada?: string
    encargoToken?: string
  }
  cartLineId?: string
}

/** Un paquete = los productos de una misma bodega de origen. Cada uno se despacha y cobra el envío por separado. */
export type PaqueteCheckout = {
  bodegaId: string
  bodegaNombre: string
  bodegaDireccion?: string
  bodegaTelefono?: string
  bodegaPermiteRetiro: boolean
  /** Envío propio del negocio: la tarifa la fijó el negocio; el servidor la vuelve a calcular. */
  envioPropio?: { tarifa: number } | null
  empresaNombre?: string | null
  items: ItemCheckout[]
  subtotal: number
}

export type BodegaRetiro = {
  id: unknown
  nombre: string
  direccion?: string
  telefono?: string
}

export type OpcionEnvio = {
  value: string
  label: string
  sub: string
  precio: number
  /** true = el costo no lo cobra HotClick (ej. encomienda), se muestra "Varía" en vez de un monto. */
  varia?: boolean
  badge: string | null
  badgeColor?: string
  needsAddress: boolean
}

/**
 * Retiro en tienda solo si el carrito entero es de una bodega que lo permite.
 */
export function bodegaRetiroDesdeItems(items: ItemCheckout[]): BodegaRetiro | null {
  const bodegasEnCarrito = [...new Set(items.map((i) => i.bodegaId).filter((id) => id !== null && id !== undefined && id !== ''))]
  return bodegasEnCarrito.length === 1 && items.length > 0 && items.every((i) => i.bodegaPermiteRetiro)
    ? {
        id: bodegasEnCarrito[0],
        nombre: items[0].bodegaNombre || 'la tienda',
        direccion: items[0].bodegaDireccion,
        telefono: items[0].bodegaTelefono,
      }
    : null
}

/**
 * Agrupa el carrito en paquetes por bodega de origen — un paquete por vendedor,
 * cada uno con su propio envío. Espeja `CheckoutPaquetesPlanner.bodegaDeOrigen` del backend.
 */
export function paquetesDesdeItems(items: ItemCheckout[]): PaqueteCheckout[] {
  const grupos = new Map<string, PaqueteCheckout>()
  for (const item of items) {
    const key = item.bodegaId !== null && item.bodegaId !== undefined && item.bodegaId !== ''
      ? String(item.bodegaId)
      : PAQUETE_SIN_BODEGA
    let grupo = grupos.get(key)
    if (!grupo) {
      grupo = {
        bodegaId: key,
        bodegaNombre: item.bodegaNombre || 'HotClick',
        bodegaDireccion: item.bodegaDireccion,
        bodegaTelefono: item.bodegaTelefono,
        bodegaPermiteRetiro: Boolean(item.bodegaPermiteRetiro),
        envioPropio: item.bodegaEnvioPropio ? { tarifa: Math.max(0, Number(item.bodegaEnvioPropioTarifa) || 0) } : null,
        empresaNombre: item.empresaNombre,
        items: [],
        subtotal: 0,
      }
      grupos.set(key, grupo)
    }
    // QA 2026-11-30 (B1): si el primer producto no traía la tienda, se toma la de otro del mismo paquete.
    if (!grupo.empresaNombre?.trim() && item.empresaNombre?.trim()) grupo.empresaNombre = item.empresaNombre
    grupo.items.push(item)
    grupo.subtotal += precioUnitarioEfectivo(item) * (item.cantidad ?? 0)
  }
  return [...grupos.values()]
}

/** Cantidad de emprendimientos distintos representados en el carrito — dispara el aviso de varios vendedores. */
export function cantidadEmprendimientos(items: ItemCheckout[]): number {
  // QA 2026-11-30 (B1): se cuenta por id del negocio (o su bodega), no por el nombre, que puede faltar o repetirse.
  const claves = new Set(items.map((i) => {
    if (i.empresaId != null) return `empresa-${i.empresaId}`
    const bodega = i.bodegaId
    return bodega !== null && bodega !== undefined && bodega !== '' ? `bodega-${String(bodega)}` : i.empresaNombre || i.bodegaNombre
  }).filter(Boolean))
  return claves.size
}

export function bodegaRetiroDePaquete(paquete: PaqueteCheckout): BodegaRetiro | null {
  return paquete.bodegaPermiteRetiro
    ? { id: paquete.bodegaId, nombre: paquete.bodegaNombre, direccion: paquete.bodegaDireccion, telefono: paquete.bodegaTelefono }
    : null
}

/**
 * H-89: sin provincia y cantón todavía no se sabe si el destino es GAM. Mientras tanto se usa la tarifa normal del
 * GAM (la misma que muestra el carrito), así la opción marcada y el total dicen el mismo monto.
 */
export function destinoPendiente(provincia: string | null | undefined, canton: string | null | undefined): boolean {
  return !provincia?.trim() || !canton?.trim()
}

/** Método de envío de cada paquete según el destino: el normal pasa a GAM o fuera de GAM; el rápido solo en GAM. */
export function metodosEnvioSegunDestino(
  base: Record<string, string>,
  destinoGAM: boolean,
  pendiente: boolean,
): Record<string, string> {
  const normal = destinoGAM || pendiente ? 'ENVIO_NORMAL_GAM' : 'ENVIO_NORMAL_FUERA_GAM'
  const resultado: Record<string, string> = {}
  for (const [id, valor] of Object.entries(base)) {
    resultado[id] = valor.startsWith('ENVIO_NORMAL') || (valor === 'ENVIO_RAPIDO' && !destinoGAM) ? normal : valor
  }
  return resultado
}

/**
 * Fila «Envío total» del paso de entrega. H-89: sin dirección dice «Se calcula con tu dirección» en vez de un monto
 * que puede no coincidir con la opción marcada; con encomienda (costo 0 para HotClick) dice «Varía».
 */
export function textoEnvioTotal(
  estado: { necesitaDireccion: boolean; destinoPendiente: boolean; envioVaria: boolean; costoEnvio: number },
  t: (clave: string) => string,
): string {
  if (estado.necesitaDireccion && estado.destinoPendiente) return t('checkout.f.envioSeCalcula')
  if (estado.envioVaria && estado.costoEnvio === 0) return t('checkout.f.varia')
  return formatPrice(estado.costoEnvio)
}

/** Método de envío con el que arranca un paquete: el del negocio si entrega él mismo, si no el normal de HotClick. */
export function metodoPorDefecto(paquete: { envioPropio?: { tarifa: number } | null }): string {
  return paquete.envioPropio ? METODO_ENVIO_PROPIO : 'ENVIO_NORMAL_GAM'
}

/** Costo de envío de un paquete según el método elegido; el envío propio usa la tarifa que fijó el negocio. */
export function costoEnvioPaquete(
  paquete: { envioPropio?: { tarifa: number } | null },
  metodo: string | undefined,
): number {
  if (metodo === METODO_ENVIO_PROPIO) return paquete.envioPropio ? Math.max(0, paquete.envioPropio.tarifa) : 0
  return metodo ? SHIPPING_COSTS[metodo] ?? 0 : 0
}

/**
 * Opciones que ve el comprador para un paquete: un solo envío normal (GAM o fuera) y el rápido solo en GAM.
 * Si el negocio entrega él mismo, esa es la opción de envío (no se ofrece el de HotClick); el retiro sigue si existe.
 */
export function opcionesEnvioDestino(
  bodegaRetiro: BodegaRetiro | null,
  destinoGAM: boolean,
  pendiente: boolean,
  envioPropio: { tarifa: number } | null | undefined = null,
): OpcionEnvio[] {
  if (envioPropio) return opcionesEnvio(bodegaRetiro, envioPropio)
  const normalDescartado = destinoGAM || pendiente ? 'ENVIO_NORMAL_FUERA_GAM' : 'ENVIO_NORMAL_GAM'
  return opcionesEnvio(bodegaRetiro).filter((o) => o.value !== normalDescartado && !(o.value === 'ENVIO_RAPIDO' && !destinoGAM))
}

export function opcionesEnvio(bodegaRetiro: BodegaRetiro | null, envioPropio: { tarifa: number } | null | undefined = null): OpcionEnvio[] {
  const retiro: OpcionEnvio[] = bodegaRetiro ? [{
    value: 'RETIRO_EN_TIENDA',
    label: `Retiro en ${bodegaRetiro.nombre}`,
    sub: [bodegaRetiro.direccion, bodegaRetiro.telefono ? formatTelefonoCR(bodegaRetiro.telefono) : ''].filter(Boolean).join(' · ') || 'Gratis · Lo coordinamos al confirmar',
    precio: 0,
    badge: null,
    needsAddress: false,
  }] : []
  if (envioPropio) {
    // El negocio entrega él mismo: sin repartidor de HotClick. La tarifa es la de su bodega (el servidor la recalcula).
    return [{
      value: METODO_ENVIO_PROPIO,
      label: 'Envío del negocio',
      sub: 'El negocio te lo entrega y se comunica con vos para coordinar',
      precio: Math.max(0, envioPropio.tarifa),
      badge: null,
      needsAddress: true,
    }, ...retiro]
  }
  // Orden del Figma (29:1248): normal, rápido, encomienda y, si la tienda lo permite, retiro al final.
  // H-89: los montos salen de SHIPPING_COSTS (los del ADMIN), los mismos que suma el total.
  return [
    {
      value: 'ENVIO_NORMAL_GAM',
      label: 'Envío Normal — GAM',
      sub: `${TEXTO_TIEMPO_ENVIO.normalGam} · Incluye número de rastreo`,
      precio: SHIPPING_COSTS.ENVIO_NORMAL_GAM,
      badge: null,
      needsAddress: true,
    },
    {
      value: 'ENVIO_NORMAL_FUERA_GAM',
      label: 'Envío Normal — Fuera de la GAM',
      sub: `${TEXTO_TIEMPO_ENVIO.fueraGam} · Incluye número de rastreo`,
      precio: SHIPPING_COSTS.ENVIO_NORMAL_FUERA_GAM,
      badge: null,
      needsAddress: true,
    },
    {
      value: 'ENVIO_RAPIDO',
      label: 'Envío Rápido (Express)',
      sub: `${TEXTO_TIEMPO_ENVIO.rapido} en la GAM · Pago previo obligatorio`,
      precio: SHIPPING_COSTS.ENVIO_RAPIDO,
      badge: 'Pago previo',
      badgeColor: 'bg-hc-warning-bg text-hc-warning border-hc-warning/30',
      needsAddress: true,
    },
    {
      value: 'ENCOMIENDA_PROPIA',
      label: 'Tu encomienda preferida',
      sub: 'Lo dejamos en el punto de tu mensajero o encomienda favorita — el costo lo cobra la empresa de transporte al recibir',
      precio: 0,
      varia: true,
      badge: null,
      needsAddress: true,
    },
    ...retiro,
  ]
}

export function validatePhone(v: string, t: (key: string) => string): string {
  const d = digitosTelefonoCR(v)
  if (!v.trim()) return t('checkout.phoneRequired')
  if (d.length < 8) return t('checkout.phoneInvalid')
  return ''
}

export function validateAddress(v: string, t: (key: string) => string): string {
  if (!v.trim()) return t('checkout.addressRequired')
  if (v.trim().length < 10) return t('checkout.addressMin')
  return ''
}

export function validateGuestEmail(v: string, t: (key: string) => string): string {
  if (!v.trim()) return t('checkout.guestEmailRequired')
  if (!isValidEmail(v)) return t('checkout.guestEmailInvalid')
  return ''
}

/** Teléfono invitado: obligatorio para envío (no retiro). */
export function validateGuestPhone(
  v: string,
  metodoEnvio: string,
  t: (key: string) => string,
): string {
  if (metodoEnvio === 'RETIRO_EN_TIENDA') return ''
  return validatePhone(v, t)
}

/** Agrega a las notas del pedido la encomienda que eligió el comprador en cada paquete. */
export function notasConEncomienda(
  notas: string,
  paquetes: PaqueteCheckout[],
  metodos: Record<string, string>,
  encomiendas: Record<string, string>,
): string {
  const lineas = paquetes
    .filter((p) => metodos[p.bodegaId] === 'ENCOMIENDA_PROPIA' && encomiendas[p.bodegaId]?.trim())
    .map((p) => `Encomienda ${p.empresaNombre || p.bodegaNombre}: ${encomiendas[p.bodegaId].trim()}`)
  return [notas.trim(), ...lineas].filter(Boolean).join(' | ')
}
