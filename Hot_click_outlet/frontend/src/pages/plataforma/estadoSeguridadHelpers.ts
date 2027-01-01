import type { TonoChip } from './piezas'

export type EstadoSeguridadDatos = {
  respaldo: { estado: string; ultimoOk: string | null; ultimoFallo: string | null }
  dependencias: { estado: string; fecha: string | null; url: string | null }
}

type Vista = { etiqueta: string; tono: TonoChip }

const SIN_DATO: Vista = { etiqueta: 'Sin dato', tono: 'neutro' }

const RESPALDO: Record<string, Vista> = {
  AL_DIA: { etiqueta: 'Al día', tono: 'ok' },
  ATRASADO: { etiqueta: 'Atrasado', tono: 'aviso' },
  FALLO: { etiqueta: 'Falló el último', tono: 'alerta' },
}

const DEPENDENCIAS: Record<string, Vista> = {
  OK: { etiqueta: 'Sin fallos graves', tono: 'ok' },
  ATRASADO: { etiqueta: 'Atrasado', tono: 'aviso' },
  REVISAR: { etiqueta: 'Revisar', tono: 'alerta' },
}

export const vistaRespaldo = (estado: string): Vista => RESPALDO[estado] ?? SIN_DATO

export const vistaDependencias = (estado: string): Vista => DEPENDENCIAS[estado] ?? SIN_DATO

export function estadoSeguridadDe(data: unknown): EstadoSeguridadDatos {
  const raiz = (data ?? {}) as Partial<EstadoSeguridadDatos>
  return {
    respaldo: { estado: 'SIN_DATO', ultimoOk: null, ultimoFallo: null, ...raiz.respaldo },
    dependencias: { estado: 'SIN_DATO', fecha: null, url: null, ...raiz.dependencias },
  }
}

export function fechaHora(iso: string | null): string {
  if (!iso) return '—'
  const fecha = new Date(iso)
  if (Number.isNaN(fecha.getTime())) return '—'
  return new Intl.DateTimeFormat('es-CR', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'America/Costa_Rica' }).format(fecha)
}
