import api from '@/services/api'
import type { AvisoNegocio } from './mensajeAvisoNegocio'

/*
 * Rutas de reparto (Pieza 3 de la spec de contra entrega). Contrato de la Pieza 2:
 * admin en /api/admin/rutas y público por token en /api/repartidor/{token}.
 */

export type ResultadoParada = 'PENDIENTE' | 'ENTREGADO' | 'NO_ENTREGADO'

/** M-QR: cobro por QR de ONVO de una parada. ABIERTO trae url, monto y vencimiento; PAGADO = solo entregar. */
export type CobroQr = {
  estado: 'ABIERTO' | 'PAGADO'
  url?: string | null
  monto?: number | null
  expiraEn?: string | null
}

export type Parada = {
  pedidoId: number
  numeroPedido: string
  orden: number
  resultado: ResultadoParada
  comprador: { nombre: string; telefono: string }
  direccion: { texto: string; referencias?: string | null }
  negocio: { nombre: string; telefono: string; direccionRecogida: string }
  cobrarEfectivo: number
  /** M-QR: puede faltar si el backend aún no lo envía. */
  cobroQr?: CobroQr | null
}

export type EstadoCobroQr = 'pagado' | 'abierto' | 'disponible' | null

/**
 * M-QR: qué mostrar del cobro por QR en la parada. «disponible» = parada pendiente con efectivo por cobrar y sin QR.
 * Un QR abierto sin url válida (https) no se muestra.
 */
export function estadoCobroQr(p: Pick<Parada, 'resultado' | 'cobrarEfectivo' | 'cobroQr'>): EstadoCobroQr {
  if (p.cobroQr?.estado === 'PAGADO') return 'pagado'
  if (p.resultado !== 'PENDIENTE') return null
  if (p.cobroQr?.estado === 'ABIERTO' && esUrlPago(p.cobroQr.url)) return 'abierto'
  return p.cobrarEfectivo > 0 ? 'disponible' : null
}

/** Solo enlaces https (o http en desarrollo local) se muestran como QR o enlace. */
export function esUrlPago(url: unknown): url is string {
  if (typeof url !== 'string') return false
  try {
    const u = new URL(url)
    return u.protocol === 'https:' || (u.protocol === 'http:' && ['localhost', '127.0.0.1'].includes(u.hostname))
  } catch {
    return false
  }
}

/** Código HTTP de un error de axios, o undefined. */
export function estadoHttp(error: unknown): number | undefined {
  return (error as { response?: { status?: number } } | null)?.response?.status
}

export type RutaPublica = { repartidor: string; fecha: string; paradas: Parada[] }

export type ParadaAdmin = {
  pedidoId: number
  numeroPedido?: string
  orden: number
  resultado: ResultadoParada
  efectivoReportado?: number | null
  motivo?: string | null
  /** Colones a cobrar en efectivo; puede faltar si el backend aún no lo envía. */
  cobrarEfectivo?: number | null
  /** true cuando el admin ya confirmó el efectivo; puede faltar. */
  efectivoConfirmado?: boolean | null
}

export type AccionEfectivo = 'confirmar' | 'confirmado' | null

/** Normaliza los campos de efectivo de una parada: montos inválidos o ausentes → 0, confirmado solo si es true. */
export function efectivoDeParada(p: Pick<ParadaAdmin, 'cobrarEfectivo' | 'efectivoConfirmado'>): { cobrar: number; confirmado: boolean } {
  const n = Number(p.cobrarEfectivo)
  return { cobrar: Number.isFinite(n) && n > 0 ? n : 0, confirmado: p.efectivoConfirmado === true }
}

/** Qué mostrar en la parada: botón para confirmar, etiqueta de confirmado o nada. */
export function accionEfectivo(p: Pick<ParadaAdmin, 'resultado' | 'cobrarEfectivo' | 'efectivoConfirmado'>): AccionEfectivo {
  if (p.resultado !== 'ENTREGADO') return null
  const { cobrar, confirmado } = efectivoDeParada(p)
  if (confirmado) return 'confirmado'
  return cobrar > 0 ? 'confirmar' : null
}

/** Un 400 que dice que ya fue confirmado se trata como hecho. */
export function esYaConfirmado(error: unknown): boolean {
  const resp = (error as { response?: { status?: number; data?: unknown } } | null)?.response
  if (resp?.status !== 400) return false
  const d = resp.data as { message?: unknown; mensaje?: unknown; error?: unknown } | string | undefined
  const textos = typeof d === 'string' ? [d] : [d?.message, d?.mensaje, d?.error]
  return textos.some((x) => typeof x === 'string' && /ya fue confirmad/i.test(x))
}

export type RutaAdmin = {
  id: number
  nombreRepartidor: string
  telefonoWhatsapp: string
  creadaEn?: string
  expiraEn?: string
  estado?: 'ACTIVA' | 'VENCIDA' | 'REVOCADA'
  revocada?: boolean
  paradas: ParadaAdmin[]
}

export type EstadoRuta = 'activa' | 'vencida' | 'revocada'

/** Usa el `estado` del backend; si no viene, lo deduce de `revocada` y `expiraEn`. */
export function estadoRuta(ruta: Pick<RutaAdmin, 'estado' | 'revocada' | 'expiraEn'>, ahora = Date.now()): EstadoRuta {
  if (ruta.estado) return ruta.estado.toLowerCase() as EstadoRuta
  if (ruta.revocada) return 'revocada'
  if (ruta.expiraEn && new Date(ruta.expiraEn).getTime() < ahora) return 'vencida'
  return 'activa'
}

export type RutaCreada = { id: number; url: string; whatsappUrl: string }

export const MOTIVO_MAX = 200

/** Las respuestas pueden venir envueltas en ResponseDTO ({ data }) o sin envolver. */
export function desenvolver<T>(cuerpo: unknown): T {
  if (cuerpo && typeof cuerpo === 'object' && 'data' in cuerpo && !Array.isArray(cuerpo)) {
    const interno = (cuerpo as { data: unknown }).data
    if (interno !== undefined && interno !== null) return interno as T
  }
  return cuerpo as T
}

export const rutasRepartoService = {
  listar: async () => desenvolver<RutaAdmin[]>((await api.get('/admin/rutas')).data) ?? [],
  crear: async (nombreRepartidor: string, telefonoWhatsapp: string, pedidoIds: number[]) =>
    desenvolver<RutaCreada>((await api.post('/admin/rutas', { nombreRepartidor, telefonoWhatsapp, pedidoIds })).data),
  revocar: (id: number) => api.post(`/admin/rutas/${id}/revocar`),
  /** «Avisar al negocio»: un aviso por negocio de la ruta; el servidor ya deja solo los productos de cada uno. */
  avisosNegocio: async (id: number) =>
    desenvolver<AvisoNegocio[]>((await api.get(`/admin/rutas/${id}/avisos-negocio`)).data) ?? [],
  confirmarEfectivo: (pedidoId: number) => api.put(`/pedidos/${pedidoId}/efectivo-recibido`),
}

export const repartidorService = {
  ver: async (token: string) => desenvolver<RutaPublica>((await api.get(`/repartidor/${encodeURIComponent(token)}`)).data),
  entregado: (token: string, pedidoId: number, efectivoRecibido?: number) =>
    api.post(`/repartidor/${encodeURIComponent(token)}/pedidos/${pedidoId}/entregado`,
      efectivoRecibido === undefined ? {} : { efectivoRecibido }),
  noEntregado: (token: string, pedidoId: number, motivo: string) =>
    api.post(`/repartidor/${encodeURIComponent(token)}/pedidos/${pedidoId}/no-entregado`, { motivo }),
  cobroQr: async (token: string, pedidoId: number) =>
    desenvolver<CobroQr>((await api.post(`/repartidor/${encodeURIComponent(token)}/pedidos/${pedidoId}/cobro-qr`)).data),
  cancelarCobroQr: (token: string, pedidoId: number) =>
    api.post(`/repartidor/${encodeURIComponent(token)}/pedidos/${pedidoId}/cobro-qr/cancelar`),
}

/** Igual que ContraEntregaPolitica.esEnvioNormal del backend. */
export function esEnvioNormal(metodoEnvio: unknown): boolean {
  if (typeof metodoEnvio !== 'string') return false
  const m = metodoEnvio.toUpperCase()
  return m.startsWith('ENVIO_NORMAL') || m === 'DOMICILIO'
}

const DESPACHABLES = new Set(['PENDIENTE', 'PAGADO', 'CONFIRMADO', 'PREPARANDO', 'EN_PREPARACION', 'ENVIADO'])

/** Filtro de pantalla; el backend vuelve a validar al crear la ruta. */
export function esDespachable(estado: unknown): boolean {
  return typeof estado === 'string' && DESPACHABLES.has(estado.toUpperCase())
}

export function urlMapaDireccion(direccion: string): string {
  return `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(direccion)}`
}

export function digitosTelefono(telefono: string | null | undefined): string {
  return (telefono ?? '').replace(/\D/g, '')
}

/** wa.me con el número tal como lo guardó la tienda; sin prefijo se asume Costa Rica (506). */
export function urlWhatsapp(telefono: string | null | undefined, mensaje?: string): string | null {
  const d = digitosTelefono(telefono)
  if (d.length < 8) return null
  const numero = d.length === 8 ? `506${d}` : d
  return mensaje ? `https://wa.me/${numero}?text=${encodeURIComponent(mensaje)}` : `https://wa.me/${numero}`
}

/** Colones enteros, 0 o más. Vacío o con decimales → null. */
export function leerColones(valor: string): number | null {
  const limpio = valor.replace(/[\s.,₡]/g, '')
  if (!/^\d+$/.test(limpio)) return null
  const n = Number(limpio)
  return Number.isSafeInteger(n) ? n : null
}

/**
 * S-045: fecha de la ruta (AAAA-MM-DD) con el formato del idioma activo. Se arma como fecha local para que
 * en Costa Rica (UTC-6) no salga el día anterior. Si no es una fecha válida, se deja como vino.
 */
export function fechaRuta(valor: string, idioma: string): string {
  const partes = /^(\d{4})-(\d{2})-(\d{2})/.exec(valor ?? '')
  if (!partes) return valor
  const fecha = new Date(Number(partes[1]), Number(partes[2]) - 1, Number(partes[3]))
  if (Number.isNaN(fecha.getTime())) return valor
  return new Intl.DateTimeFormat(idioma || 'es', { dateStyle: 'medium' }).format(fecha)
}

export function ordenarParadas<T extends { orden: number }>(paradas: T[]): T[] {
  return [...paradas].sort((a, b) => a.orden - b.orden)
}
