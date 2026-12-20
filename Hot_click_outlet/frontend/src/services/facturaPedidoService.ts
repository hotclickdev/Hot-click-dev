import api from './api'

/** Estado de la factura electrónica de un pedido, visto por el comprador. */
export type FacturaPedidoComprador = {
  disponible: boolean
  puedePedir: boolean
  motivo: string | null
  hasta: string | null
  estado: string | null
}

export type ObligacionNegocio = {
  id: number
  numeroPedido: string | null
  estado: string
  modalidad: 'NEGOCIO' | 'HOTCLICK'
  solicitadaEn: string
  fechaLimite: string
  diasRestantes: number
  recargoCrc: number | null
  puedeSubirXml: boolean
  tieneXml: boolean
  enlaceUrl?: string
  enlaceMontoCrc?: number
  /** Solo para el propietario: datos del comprador para emitir la factura. */
  receptor?: { cedula: string; nombre: string; correo: string }
}

export type ResumenFacturaPedidos = {
  activo: boolean
  suspendido: boolean
  obligaciones: ObligacionNegocio[]
}

export type FilaAdminObligacion = {
  id: number
  empresaId: number
  pedidoId: number
  numeroPedido: string | null
  estado: string
  modalidad: string
  solicitadaEn: string
  fechaLimite: string
  recargoCrc: number | null
  suspendidaEn: string | null
  aContactarEn: string | null
  contactado: boolean
  contactoNota: string | null
  enlaceIntentos: number
  enlaceUltimoError: string | null
  diasSuspendido?: number
  negocio?: string | null
  correo?: string | null
  telefono?: string | null
}

export type TableroObligaciones = {
  activo: boolean
  conteos: Record<string, number>
  recargoPorCobrarCrc: number
  recargoCobradoCrc: number
  obligaciones: FilaAdminObligacion[]
  atascadas: FilaAdminObligacion[]
  suspendidos: FilaAdminObligacion[]
  aContactar: number
}

function datos<T>(respuesta: unknown): T | null {
  const cuerpo = (respuesta as { data?: unknown } | null)?.data
  if (cuerpo && typeof cuerpo === 'object' && 'success' in cuerpo && 'data' in cuerpo) return ((cuerpo as { data?: T | null }).data ?? null)
  return (cuerpo ?? null) as T | null
}

export function facturaDelComprador(respuesta: unknown): FacturaPedidoComprador | null {
  return datos<FacturaPedidoComprador>(respuesta)
}

/** Sin datos devuelve un resumen vacío y apagado (nunca `null`). */
export function resumenFacturaPedidos(respuesta: unknown): ResumenFacturaPedidos {
  const d = datos<Partial<ResumenFacturaPedidos>>(respuesta)
  return { activo: d?.activo === true, suspendido: d?.suspendido === true, obligaciones: Array.isArray(d?.obligaciones) ? d.obligaciones : [] }
}

export function tableroObligaciones(respuesta: unknown): TableroObligaciones {
  const d = datos<Partial<TableroObligaciones>>(respuesta)
  return {
    activo: d?.activo === true,
    conteos: d?.conteos ?? {},
    recargoPorCobrarCrc: d?.recargoPorCobrarCrc ?? 0,
    recargoCobradoCrc: d?.recargoCobradoCrc ?? 0,
    obligaciones: Array.isArray(d?.obligaciones) ? d.obligaciones : [],
    atascadas: Array.isArray(d?.atascadas) ? d.atascadas : [],
    suspendidos: Array.isArray(d?.suspendidos) ? d.suspendidos : [],
    aContactar: d?.aContactar ?? 0,
  }
}

export const facturaPedidoService = {
  /** Comprador: solo sus pedidos. */
  estadoComprador: (pedidoId: number | string) => api.get(`/comprador/pedidos/${pedidoId}/factura`),
  pedirFactura: (pedidoId: number | string, cuerpo: { cedula: string; nombre: string; correo: string }) =>
    api.post(`/comprador/pedidos/${pedidoId}/factura`, cuerpo),
  /** Negocio: la empresa sale de la sesión. */
  resumen: () => api.get('/empresa/factura-pedidos'),
  subirXml: (id: number, xml: File) => {
    const fd = new FormData()
    fd.append('xml', xml)
    return api.post(`/empresa/factura-pedidos/${id}/xml`, fd)
  },
  /** Solo ADMIN. */
  tablero: (estado?: string) => api.get('/admin/factura-obligaciones', { params: { estado: estado || undefined } }),
  contactado: (id: number, nota: string) => api.put(`/admin/factura-obligaciones/${id}/contactado`, { nota }),
  interruptor: (activo: boolean) => api.put('/admin/factura-obligaciones/interruptor', { activo }),
}
