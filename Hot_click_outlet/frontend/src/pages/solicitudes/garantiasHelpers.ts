/** Solicitud de garantía tal como la devuelve `/api/garantias/solicitudes` (S-025). */
export interface SolicitudGarantiaItem {
  id: number | string
  estado?: string
  descripcion?: string
  notasAdmin?: string | null
  fechaCreacion?: string
  productoId?: number | null
  productoNombre?: string | null
  productoImagenUrl?: string | null
  pedidoId?: number | null
  numeroPedido?: string | null
  usuarioNombre?: string | null
}

/** Mismos estados que acepta el backend (`SolicitudGarantiaController.ESTADOS_VALIDOS`). */
export const ESTADOS_GARANTIA = ['PENDIENTE', 'EN_REVISION', 'APROBADA', 'RECHAZADA', 'RESUELTA'] as const
export type EstadoGarantia = (typeof ESTADOS_GARANTIA)[number]

export function estadoGarantia(estado?: string): EstadoGarantia {
  return (ESTADOS_GARANTIA as readonly string[]).includes(estado ?? '') ? (estado as EstadoGarantia) : 'PENDIENTE'
}

/** Chip por estado con los tokens del manual: verde ok, ámbar en curso, gris cerrado. */
export const CLASE_CHIP_GARANTIA: Record<EstadoGarantia, string> = {
  PENDIENTE: 'bg-hc-warning-bg text-hc-warning',
  EN_REVISION: 'bg-hc-blue-50 text-hc-blue-600',
  APROBADA: 'bg-hc-green-50 text-hc-success-text',
  RECHAZADA: 'bg-hc-n-100 text-hc-n-600',
  RESUELTA: 'bg-hc-green-50 text-hc-success-text',
}

/** Abiertas = el comprador todavía espera algo (no rechazada ni resuelta). */
export function garantiasAbiertas(lista: SolicitudGarantiaItem[]): number {
  return lista.filter((g) => {
    const e = estadoGarantia(g.estado)
    return e !== 'RECHAZADA' && e !== 'RESUELTA'
  }).length
}

/** El interceptor de `api` ya desenvuelve `{ success, data }`; se acepta también el sobre. */
export function listaGarantias(data: unknown): SolicitudGarantiaItem[] {
  if (Array.isArray(data)) return data as SolicitudGarantiaItem[]
  if (data && typeof data === 'object' && 'data' in data) {
    const inner = (data as { data: unknown }).data
    if (Array.isArray(inner)) return inner as SolicitudGarantiaItem[]
  }
  return []
}

/** Etiqueta del pedido: el número legible si viene, si no el id. Vacío si la solicitud no tiene pedido. */
export function etiquetaPedidoGarantia(g: SolicitudGarantiaItem): string {
  const numero = g.numeroPedido?.trim()
  if (numero) return numero
  return g.pedidoId != null ? `#${g.pedidoId}` : ''
}

export const QUERY_MIS_GARANTIAS = ['mis-garantias-solicitudes'] as const
export const QUERY_GARANTIAS_NEGOCIO = ['garantias-negocio'] as const
