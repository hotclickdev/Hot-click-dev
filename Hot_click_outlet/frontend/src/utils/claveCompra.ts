import { nuevaClave } from './claveAlta'
import type { CheckoutPayload } from '@/types/pedido'

export const CLAVE_COMPRA_SESION = 'hc-intento-compra'

/** Resumen corto del texto: en el almacenamiento no quedan la dirección ni las notas. */
function resumen(texto: string): string {
  let a = 0x811c9dc5
  let b = 0x01000193
  for (let i = 0; i < texto.length; i++) {
    const c = texto.codePointAt(i) ?? 0
    a = Math.imul(a ^ c, 0x01000193)
    b = Math.imul(b ^ c, 0x85ebca6b)
  }
  return `${texto.length}-${(a >>> 0).toString(16)}-${(b >>> 0).toString(16)}`
}

/** El token del QR y la atribución publicitaria cambian entre reintentos sin que cambie la compra. */
function huellaDeCompra(payload: CheckoutPayload): string {
  return resumen(JSON.stringify({ ...payload, posQrToken: undefined, atribucion: undefined }))
}

function guardada(): { huella?: string; clave?: string } | null {
  try {
    return JSON.parse(sessionStorage.getItem(CLAVE_COMPRA_SESION) ?? 'null')
  } catch {
    return null
  }
}

/**
 * Clave única por intento de compra: la misma compra repite la clave (doble clic, reintento, recarga de la
 * pestaña) y el servidor no crea otro pedido; si la compra cambia, lleva otra clave.
 */
export function configClaveCompra(payload: CheckoutPayload): { headers: { 'X-Idempotency-Key': string } } {
  const huella = huellaDeCompra(payload)
  const previa = guardada()
  const clave = previa?.huella === huella && previa.clave ? previa.clave : nuevaClave()
  try {
    sessionStorage.setItem(CLAVE_COMPRA_SESION, JSON.stringify({ huella, clave }))
  } catch { /* sin almacenamiento: la clave vale solo para este envío */ }
  return { headers: { 'X-Idempotency-Key': clave } }
}

/** Al cancelar o empezar de nuevo, la siguiente compra es otro intento. */
export function olvidarClaveCompra(): void {
  try {
    sessionStorage.removeItem(CLAVE_COMPRA_SESION)
  } catch { /* sin almacenamiento disponible */ }
}
