import type { RecoleccionCreatePayload, SolicitudRecoleccion } from './recoleccionTipos'
import { formatPrice } from '@/utils/format'

export function listaRecolecciones(data: unknown): SolicitudRecoleccion[] {
  if (Array.isArray(data)) return data as SolicitudRecoleccion[]
  if (data && typeof data === 'object' && 'data' in data) {
    const inner = (data as { data: unknown }).data
    if (Array.isArray(inner)) return inner as SolicitudRecoleccion[]
  }
  return []
}

export function formatoTarifa(colones: number | null | undefined): string {
  if (colones == null) return 'Pendiente'
  return formatPrice(colones)
}

/** Datos de un pedido que sirven para pedir «HotClick lo lleva» sin escribirlos otra vez. */
export type PedidoParaRecoleccion = Readonly<{ id: string; cliente: string; telefono?: string; direccion: string }>

export function inicialDePedido(pedido: PedidoParaRecoleccion): Partial<RecoleccionCreatePayload> {
  return {
    contactoEntrega: pedido.cliente.trim(),
    telefonoEntrega: pedido.telefono?.trim() ?? '',
    direccionEntrega: pedido.direccion.trim(),
    notas: `Pedido #${pedido.id}`,
  }
}
