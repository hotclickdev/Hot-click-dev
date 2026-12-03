import { formatPrice } from '@/utils/format'
import { WHATSAPP } from './checkoutHelpers'

type PagoDataSinpe = {
  numeroPedido?: string
}

type SinpeWhatsAppDeps = {
  pagoData: PagoDataSinpe | null
  sinpeNombre: string
  sinpeCedula: string
  sinpeTelefono: string
  totalFinal: number
}

/**
 * Abre WhatsApp con los datos del pedido (SINPE por ONVO o efectivo) para avisar a soporte.
 */
export function ejecutarSinpeWhatsApp({ pagoData, sinpeNombre, sinpeCedula, sinpeTelefono, totalFinal }: SinpeWhatsAppDeps) {
  const numeroPedido = pagoData?.numeroPedido ?? ''
  const msg = encodeURIComponent(
    `Hola HotClick\n\n*Mi pedido*\n\n` +
      `Nombre: ${sinpeNombre || '(sin nombre)'}\n` +
      (sinpeCedula ? `Cédula: ${sinpeCedula}\n` : '') +
      (sinpeTelefono ? `Teléfono: ${sinpeTelefono}\n` : '') +
      (numeroPedido ? `Pedido: ${numeroPedido}\n` : '') +
      `Monto: ${formatPrice(totalFinal)}\n\n` +
      `_¡Gracias!_`,
  )
  globalThis.open(`https://wa.me/${WHATSAPP}?text=${msg}`, '_blank')
}
