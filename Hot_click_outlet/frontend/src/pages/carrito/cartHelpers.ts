import type { Producto, ProductoBackend } from '@/types/producto'
import { nombreVendedor } from '@/components/comprador/productCardHelpers'
import type { ItemCarrito } from '@/types/carrito'
import { SHIPPING_COSTS, paquetesDesdeItems } from '@/pages/checkout/checkoutHelpers'
import type { ItemCheckout, PaqueteCheckout } from '@/pages/checkout/checkoutHelpers'
import { SOPORTE_WA } from '@/config/soporteTelefono'
import { esProductoCotizable } from '@/utils/precioProducto'

export const WHATSAPP_HOTCLICK = SOPORTE_WA
export const FALLBACK_CATALOGO_SIZE = 12
export const EMAIL_GUARDADO_OCULTAR_MS = 1_800
export const STOCK_MAX_VISIBLE = 99

export const KEY_EMAIL_CARRITO = 'hc-cart-email'

export function listaProductosDesdeRespuesta(data: unknown): ProductoBackend[] {
  if (Array.isArray(data)) {
    return data.filter((item): item is ProductoBackend => typeof item === 'object' && item !== null)
  }
  if (data && typeof data === 'object' && 'content' in data) {
    const content = (data as { content: unknown }).content
    if (Array.isArray(content)) {
      return content.filter((item): item is ProductoBackend => typeof item === 'object' && item !== null)
    }
  }
  return []
}

export function imagenItemCarrito(item: { imagenUrl?: string; imagenPrincipalUrl?: string }): string | undefined {
  return item.imagenUrl ?? item.imagenPrincipalUrl
}

export function subtotalItem(item: { precio?: number; cantidad: number }): number {
  return (item.precio ?? 0) * item.cantidad
}

export function urlWhatsApp(textoEncoded: string, numero = WHATSAPP_HOTCLICK): string {
  return `https://wa.me/${numero}?text=${textoEncoded}`
}

/** Número de WhatsApp en formato visible: '506XXXXXXXX' → '+506 XXXX-XXXX'. */
export function whatsAppVisible(numero = WHATSAPP_HOTCLICK): string {
  const m = /^506(\d{4})(\d{4})$/.exec(numero)
  return m ? `+506 ${m[1]} ${m[2]}` : `+${numero}`
}

/** Contexto del carrito para el asistente global: `CARRITO:items:total` (mismo formato del antiguo AICartSection). */
export function contextoCarrito(items: { nombre: string; cantidad: number }[], total: number): string {
  const resumen = items.map((i) => `${i.nombre} x${i.cantidad}`).join(', ').slice(0, 200)
  return `CARRITO:${resumen}:${total}`
}

export function emailCarritoYaCapturado(): boolean {
  return Boolean(localStorage.getItem(KEY_EMAIL_CARRITO))
}

export function guardarEmailCarritoLocal(email: string): void {
  void email
  localStorage.setItem(KEY_EMAIL_CARRITO, '1')
}

/** Un paquete del carrito: los productos de una misma bodega/vendedor, con su envío estimado. */
export type PaqueteCarrito = {
  clave: string
  negocio: string
  items: ItemCarrito[]
  subtotal: number
  /** Envío del paquete; en el carrito es 0 con `envioVaria` porque depende del destino (se cotiza en el checkout). */
  envio: number
  /** Checkout: método de envío elegido para el paquete. */
  metodo?: string
  /** Checkout: el costo lo cobra la empresa de encomienda, no HotClick. */
  envioVaria?: boolean
}

/** Paquetes del checkout con el envío del método elegido en cada uno (resumen de Figma `29:1408`, `30:2492`). */
export function paquetesConEnvioElegido(paquetes: PaqueteCheckout[], metodos: Record<string, string>): PaqueteCarrito[] {
  return paquetes.map((paquete) => {
    const metodo = metodos[paquete.bodegaId] ?? 'ENVIO_NORMAL_GAM'
    return {
      clave: paquete.bodegaId,
      negocio: nombreVendedor(paquete),
      items: paquete.items as ItemCarrito[],
      subtotal: paquete.subtotal,
      envio: SHIPPING_COSTS[metodo] ?? 0,
      metodo,
      envioVaria: metodo === 'ENCOMIENDA_PROPIA',
    }
  })
}

/**
 * Agrupa el carrito por paquete (misma regla del checkout). QA7-D1: el envío no se estima acá — sin destino
 * el carrito no sabe si es GAM (₡4.000) o fuera del GAM (₡5.500); el checkout lo cotiza con el servidor.
 */
export function paquetesDelCarrito(items: ItemCarrito[]): PaqueteCarrito[] {
  return paquetesDesdeItems(items as ItemCheckout[]).map((paquete) => ({
    clave: paquete.bodegaId,
    negocio: nombreVendedor(paquete),
    items: paquete.items as ItemCarrito[],
    subtotal: paquete.subtotal,
    envio: 0,
    envioVaria: true,
  }))
}

export function totalEnvioEstimado(paquetes: PaqueteCarrito[]): number {
  return paquetes.reduce((suma, paquete) => suma + paquete.envio, 0)
}

/**
 * Productos sugeridos de la misma tienda de un paquete que aún no están en el carrito.
 * Los productos «A cotizar» (COTIZACION o RANGO) no se sugieren: guardan ₡1 y stock 1 de relleno, no se
 * compran directo y el servidor rechaza el pago; se piden como encargo desde su ficha (QA H-73).
 */
export function sugerenciaDeLaTienda(paquete: PaqueteCarrito, candidatos: Producto[], idsEnCarrito: Set<Producto['id']>): Producto | null {
  return candidatos.find((p) => (
    !idsEnCarrito.has(p.id) && p.stock > 0 && !esProductoCotizable(p) && Boolean(p.empresaNombre) && p.empresaNombre === paquete.negocio
  )) ?? null
}
