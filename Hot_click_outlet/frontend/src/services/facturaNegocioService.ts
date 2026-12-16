import api from './api'

export type EstadoFacturaNegocio = 'PENDIENTE' | 'RECIBIDA' | 'ACEPTADA' | 'RECHAZADA' | 'VENCIDA' | 'NO_APLICA'

export type LineaDesglose = {
  productoId: number | null
  nombre: string | null
  cabys: string | null
  cabysValido: boolean
  cantidad: number
  bruto: number
  monto: number
}

export type FacturaNegocio = {
  id: number
  periodoDesde: string
  periodoHasta: string
  montoCrc: number
  fechaLimite: string
  diasRestantes: number
  estado: EstadoFacturaNegocio
  /** Solo en RECIBIDA: "Recibida, pendiente de revisión de HotClick." */
  mensajeEstado?: string | null
  clave: string | null
  totalFacturaCrc: number | null
  totalIvaCrc: number | null
  errores: string[]
  avisos: string[]
  fechaRecibida: string | null
  respuestaHacienda: string | null
  recordatorios: number
  ultimoRecordatorio: string | null
  mensajeReceptorEstado: string | null
  fechaLimiteMensajeReceptor: string | null
  desglose: LineaDesglose[]
}

export type FacturaNegocioAdmin = FacturaNegocio & {
  empresaId: number
  nombreNegocio: string | null
  cedulaEmisor: string | null
  revisada: boolean
  fechaRevision: string | null
  tieneXml: boolean
  tieneRespuestaHacienda: boolean
  mensajeReceptorDetalle: string | null
}

export type ResumenFacturaHotclick = {
  leCorrespondeFacturar: boolean
  mensajeNoAplica?: string
  pendiente: FacturaNegocio | null
  historial: FacturaNegocio[]
  quincenaEnCurso: {
    periodoDesde: string
    periodoHasta: string
    montoCrc: number
    base: 'NETO' | 'BRUTO'
    fechaLimite: string
    desglose: LineaDesglose[]
  }
  receptor: { nombre: string | null; tipoIdentificacion: string | null; cedula: string | null; correo: string | null }
  diasParaFacturar: number
  regimenHotclick: string
}

/** Un negocio con facturas sin subir (PENDIENTE, RECHAZADA o VENCIDA). */
export type NegocioConPendientes = {
  empresaId: number
  nombreNegocio: string | null
  facturas: number
  vencidas: number
  montoCrc: number
  /** IVA incluido en el monto, estimado con la tarifa general del 13 %. */
  ivaEstimadoCrc: number
  limiteMasAntiguo: string | null
  recordatorios: number
}

export type ResumenTrimestre = {
  desde: string
  hasta: string
  diasParaCierre: number
  facturasFaltantes: number
  negocios: number
  montoSinFacturarCrc: number
  ivaSinRespaldarCrc: number
}

export type FacturasPendientes = {
  negocios: NegocioConPendientes[]
  trimestre: ResumenTrimestre | null
  intervaloDias: number
  maxRecordatorios: number
}

/** Respuesta de «Facturas pendientes»; sin datos devuelve listas vacías (nunca `null`). */
export function facturasPendientes(respuesta: unknown): FacturasPendientes {
  const d = datosDe<Partial<FacturasPendientes>>(respuesta)
  return {
    negocios: Array.isArray(d?.negocios) ? d.negocios : [],
    trimestre: d?.trimestre ?? null,
    intervaloDias: d?.intervaloDias ?? 7,
    maxRecordatorios: d?.maxRecordatorios ?? 4,
  }
}

export type PaginaFacturasAdmin ={ contenido: FacturaNegocioAdmin[]; pagina: number; totalPaginas: number; total: number }

/**
 * Contenido de la respuesta de axios. El interceptor de `api.ts` ya quita el envoltorio `ResponseDTO`, así que
 * `respuesta.data` es el dato; leer `respuesta.data.data` daba `undefined` y «Facturas de negocios» se quedaba
 * cargando para siempre (QA C-21). Si el envoltorio llega sin desenvolver (`data: null`), se lee igual.
 */
export function datosDe<T>(respuesta: unknown): T | null {
  const cuerpo = (respuesta as { data?: unknown } | null)?.data
  if (cuerpo && typeof cuerpo === 'object' && 'success' in cuerpo && 'data' in cuerpo) {
    return ((cuerpo as { data?: T | null }).data ?? null)
  }
  return (cuerpo ?? null) as T | null
}

/** Página de facturas del admin; sin contenido es una página vacía (nunca `null`, que deja la tabla cargando). */
export function paginaFacturas(respuesta: unknown): PaginaFacturasAdmin {
  const pagina = datosDe<Partial<PaginaFacturasAdmin>>(respuesta)
  return {
    contenido: Array.isArray(pagina?.contenido) ? pagina.contenido : [],
    pagina: pagina?.pagina ?? 0,
    totalPaginas: pagina?.totalPaginas ?? 0,
    total: pagina?.total ?? 0,
  }
}

export const facturaNegocioService = {
  /** Negocio: la empresa sale de la sesión. */
  resumen: () => api.get('/empresa/facturas-hotclick'),
  subirXml: (id: number, xml: File, respuesta?: File | null) => {
    const fd = new FormData()
    fd.append('xml', xml)
    if (respuesta) fd.append('respuesta', respuesta)
    return api.post(`/empresa/facturas-hotclick/${id}/xml`, fd)
  },
  /** Solo ADMIN. */
  listar: (filtros: { estado?: string; desde?: string; page?: number; empresaId?: number | string }) =>
    api.get('/admin/facturas-negocio', {
      params: {
        estado: filtros.estado || undefined, desde: filtros.desde || undefined,
        empresaId: filtros.empresaId || undefined, page: filtros.page ?? 0, size: 50,
      },
    }),
  /** Facturas sin subir agrupadas por negocio y el resumen del trimestre en curso. */
  pendientes: () => api.get('/admin/facturas-negocio/pendientes'),
  detalle: (id: number) => api.get(`/admin/facturas-negocio/${id}`),
  /** RECIBIDA → ACEPTADA; recién ahí se cancelan los enlaces de cobro atados a esa factura. */
  aprobar: (id: number) => api.post(`/admin/facturas-negocio/${id}/aprobar`),
  rechazar: (id: number, motivo: string) => api.post(`/admin/facturas-negocio/${id}/rechazar`, { motivo }),
  recordar: (id: number) => api.post(`/admin/facturas-negocio/${id}/recordar`),
  generar: () => api.post('/admin/facturas-negocio/generar'),
}
