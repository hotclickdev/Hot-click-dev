import api from '@/services/api'
import useAuthStore from '@/store/authStore'
import { crearLectorSse, type EventoAsesor } from './asesorSse'

const SERVIDORES = {
  /** Copiloto que ya existe (solo dueño). */
  copiloto: { chat: '/admin/ai/chat', uso: '/admin/ai/uso', historial: '/admin/ai/historial' },
  /** Backend propio del Asesor. No tiene historial; el uso viene dentro de `/acceso`. */
  asesor: { chat: '/negocio/asesor/chat', uso: '/negocio/asesor/acceso', historial: null },
} as const

/** ÚNICO punto que cambia al conectar el backend nuevo: poner `SERVIDORES.asesor`. */
export const RUTAS_ASESOR: { chat: string; uso: string; historial: string | null } = SERVIDORES.copiloto

export type UsoAsesor = { llamadas?: number; limite?: number; habilitado?: boolean }
export type FilaHistorial = { rol: string; contenido: string }

/** Sin consultas en el plan, o ya usó todas las del mes (`limite` negativo = ilimitado). */
export function cuotaAgotada(uso: UsoAsesor | null): boolean {
  if (!uso) return false
  if (uso.habilitado === false) return true
  const limite = uso.limite ?? -1
  return limite >= 0 && (uso.llamadas ?? 0) >= limite
}

export async function cargarUso(): Promise<UsoAsesor | null> {
  const { data } = await api.get(RUTAS_ASESOR.uso) as { data: unknown }
  if (!data || typeof data !== 'object' || Array.isArray(data)) return null
  return ('uso' in data ? data.uso : data) as UsoAsesor | null
}

export async function cargarHistorial(): Promise<FilaHistorial[]> {
  if (!RUTAS_ASESOR.historial) return []
  const { data } = await api.get(RUTAS_ASESOR.historial) as { data: unknown }
  if (!Array.isArray(data)) return []
  return (data as FilaHistorial[]).filter((f) => typeof f?.contenido === 'string' && f.contenido.trim() !== '')
}

export type MotivoFallo = 'conexion' | 'rafaga' | 'permiso' | 'general'

export class FalloAsesor extends Error {
  readonly motivo: MotivoFallo
  constructor(motivo: MotivoFallo) {
    super(motivo)
    this.name = 'FalloAsesor'
    this.motivo = motivo
  }
}

function pedirChat(mensaje: string, signal: AbortSignal): Promise<Response> {
  return fetch(`/api${RUTAS_ASESOR.chat}`, {
    method: 'POST',
    cache: 'no-store',
    signal,
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      Authorization: `Bearer ${useAuthStore.getState().token ?? ''}`,
    },
    body: JSON.stringify({ message: mensaje }),
  })
}

function motivoPorEstado(estado: number): MotivoFallo {
  if (estado === 429) return 'rafaga'
  return estado === 401 || estado === 403 ? 'permiso' : 'general'
}

/** Manda la pregunta y avisa cada evento. Un corte después de `done` o `error` no cuenta como fallo. */
export async function preguntarAsesor(mensaje: string, signal: AbortSignal, alEvento: (e: EventoAsesor) => void): Promise<void> {
  let respuesta = await pedirChat(mensaje, signal)
  if (respuesta.status === 401) {
    // `fetch` no pasa por axios: una consulta con axios renueva el token vencido y se reintenta una vez.
    await cargarUso().catch(() => null)
    respuesta = await pedirChat(mensaje, signal)
  }
  if (!respuesta.ok) throw new FalloAsesor(motivoPorEstado(respuesta.status))
  if (!respuesta.body) throw new FalloAsesor('conexion')

  const lector = respuesta.body.getReader()
  const decodificador = new TextDecoder()
  const sse = crearLectorSse()
  let termino = false
  const avisar = (eventos: EventoAsesor[]) => {
    for (const e of eventos) {
      if (e.tipo === 'fin' || e.tipo === 'error') termino = true
      alEvento(e)
    }
  }
  try {
    for (;;) {
      const { done, value } = await lector.read()
      if (done) break
      avisar(sse.agregar(decodificador.decode(value, { stream: true })))
    }
    avisar(sse.cerrar())
  } catch (err: unknown) {
    if (!termino) throw err
  }
  if (!termino) throw new FalloAsesor('conexion')
}
