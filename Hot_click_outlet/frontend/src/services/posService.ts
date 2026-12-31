import api from './api'
import axios from 'axios'
import type { Id, JsonBody } from '@/types/api'

const publicApi = axios.create({ baseURL: api.defaults.baseURL })

/** Destino ONVO de config y monto exacto en colones que devuelve el backend. */
export type SinpeOnvoQrDatos = { destino: string; monto: number; moneda: string; expiracion: string }

/** B3 (PR 927): la página de pago solo se abre si es https y sin usuario/clave en la URL. */
export function esUrlPagoSegura(url: unknown): url is string {
  if (typeof url !== 'string') return false
  try {
    const u = new URL(url)
    return u.protocol === 'https:' && !u.username && !u.password && u.hostname.length > 0
  } catch {
    return false
  }
}

/** Página de pago hospedada de ONVO (tarjeta, Apple Pay, Google Pay) para el QR de caja. */
export type TarjetaOnvoQrDatos = { url: string; monto: number; moneda: string }

export const posService = {
  crearVenta:    (dto: JsonBody)     => api.post('/pos/venta', dto).then(r => r.data),
  // M4: total exacto (IVA según régimen y comprobante) sin registrar la venta.
  cotizarVenta:  (dto: JsonBody)     => api.post('/pos/venta/cotizar', dto).then(r => r.data),
  historial:     ()        => api.get('/pos/historial').then(r => r.data),
  abrirCaja:     (dto: JsonBody)     => api.post('/pos/caja/abrir', dto).then(r => r.data),
  cerrarCaja:    (id: Id, dto: JsonBody) => api.put(`/pos/caja/${id}/cerrar`, dto).then(r => r.data),
  getCajaActiva: ()        => api.get('/pos/caja/activo').then(r => r.data),
  getHistorialCaja: ()     => api.get('/pos/caja/historial').then(r => r.data),
  getFueraDeCierre: ()     => api.get('/pos/caja/fuera-de-cierre').then(r => r.data),
  getBodegas:    ()        => api.get('/bodegas').then(r => r.data),

  // QR payment sessions
  crearQrSesion:    (dto: JsonBody)          => api.post('/pos/qr', dto).then(r => r.data),
  cancelarQrSesion: (token: string)        => api.delete(`/pos/qr/${token}`).then(r => r.data),

  // Public endpoints (no auth)
  infoQrSesion:   (token: string)          => publicApi.get(`/pos/qr/pago/${token}`).then(r => r.data),
  estadoQrSesion: (token: string)          => publicApi.get(`/pos/qr/pago/${token}/estado`).then(r => r.data),
  comprobanteQrSesion: (token: string)     => publicApi.get(`/pos/qr/pago/${token}/comprobante`).then(r => r.data),
  /** Recibo por correo del cobro pagado: uno por cobro (409 si ya salió). */
  enviarReciboQr: (token: string, correo: string) =>
    publicApi.post(`/pos/qr/pago/${token}/recibo`, { correo }).then(r => r.data),
  /** SINPE Móvil por ONVO: crea y confirma el intent con identificación, tipo y SINPE (+506########) del pagador. */
  iniciarSinpeOnvoQr: (token: string, identificacion: string, tipoIdentificacion: number, telefono: string) =>
    publicApi.post<SinpeOnvoQrDatos>(`/pos/qr/pago/${token}/sinpe-onvo`, { identificacion, tipoIdentificacion, telefono }).then(r => r.data),
  /** Tarjeta: crea la sesión de checkout en ONVO y devuelve la URL de su página de pago. */
  iniciarTarjetaOnvoQr: (token: string) =>
    publicApi.post<TarjetaOnvoQrDatos>(`/pos/qr/pago/${token}/tarjeta-onvo`).then(r => r.data),
}
