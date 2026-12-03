import { precioUnitarioEfectivo } from '@/utils/precioProducto'
import { isValidEmail } from '@/utils/validators'
import { formatTelefonoCR } from '@/utils/telefono'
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

export function opcionesEnvio(bodegaRetiro: BodegaRetiro | null): OpcionEnvio[] {
  // Orden del Figma (29:1248): normal, rápido, encomienda y, si la tienda lo permite, retiro al final.
  return [
    {
      value: 'ENVIO_NORMAL_GAM',
      label: 'Envío Normal — GAM',
      sub: `${TEXTO_TIEMPO_ENVIO.normalGam} · Incluye número de rastreo`,
      precio: 4000,
      badge: null,
      needsAddress: true,
    },
    {
      value: 'ENVIO_NORMAL_FUERA_GAM',
      label: 'Envío Normal — Fuera de la GAM',
      sub: `${TEXTO_TIEMPO_ENVIO.fueraGam} · Incluye número de rastreo`,
      precio: 4000,
      badge: null,
      needsAddress: true,
    },
    {
      value: 'ENVIO_RAPIDO',
      label: 'Envío Rápido (Express)',
      sub: `${TEXTO_TIEMPO_ENVIO.rapido} en la GAM · Pago previo obligatorio`,
      precio: 5000,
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
    ...(bodegaRetiro ? [{
      value: 'RETIRO_EN_TIENDA',
      label: `Retiro en ${bodegaRetiro.nombre}`,
      sub: [bodegaRetiro.direccion, bodegaRetiro.telefono ? formatTelefonoCR(bodegaRetiro.telefono) : ''].filter(Boolean).join(' · ') || 'Gratis · Lo coordinamos al confirmar',
      precio: 0,
      badge: null,
      needsAddress: false,
    }] : []),
  ]
}

export function validatePhone(v: string, t: (key: string) => string): string {
  const d = v.replace(/\D/g, '')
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
