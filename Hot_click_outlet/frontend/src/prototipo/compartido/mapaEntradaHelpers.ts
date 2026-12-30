import { puntoDesdeEnlaceGoogle } from '@/utils/mapaGoogle'
import { dentroDeCostaRica, redondearCoordenada, type PuntoBodega } from './mapaBodegaHelpers'

/** Claves i18n (admin.vendedor.bodega.*) de los errores al fijar el punto por texto o por búsqueda. */
export type ClaveErrorEntrada =
  | 'entradaVacia'
  | 'entradaEnlaceCorto'
  | 'entradaNoReconocida'
  | 'geoFueraCR'
  | 'buscarVacio'
  | 'buscarSinResultados'
  | 'buscarError'
  | 'buscarLimite'

export type ResultadoEntrada = { punto: PuntoBodega } | { error: ClaveErrorEntrada }

const NUMERO = '(-?\\d{1,3}(?:\\.\\d+)?)'
// Separador sin cuantificadores solapados (evita retroceso cuadrático): coma/punto y coma con espacios, o solo espacios.
const COORDENADAS = new RegExp(`^\\(?\\s*${NUMERO}(?:\\s*[,;]\\s*|\\s+)${NUMERO}\\s*\\)?$`)
/** Largo máximo del texto pegado (enlace o coordenadas). */
export const MAX_TEXTO_PEGADO = 500
const ENLACE_CORTO = /^(?:https?:\/\/)?(?:maps\.app\.goo\.gl|goo\.gl\/maps|g\.co\/kgs)\b/i

/** «9.9341, -84.0877» (coma, punto y coma o espacio) → punto, o null si no son dos números válidos. */
export function puntoDesdeCoordenadas(texto: string): PuntoBodega | null {
  const m = texto.slice(0, MAX_TEXTO_PEGADO * 4).trim().match(COORDENADAS)
  if (!m) return null
  const latitud = Number(m[1])
  const longitud = Number(m[2])
  if (!Number.isFinite(latitud) || !Number.isFinite(longitud)) return null
  if (Math.abs(latitud) > 90 || Math.abs(longitud) > 180) return null
  return { latitud, longitud }
}

/** Coordenadas pegadas o enlace largo de Google Maps → punto validado dentro de Costa Rica. */
export function puntoDesdeTexto(texto: string): ResultadoEntrada {
  const limpio = texto.slice(0, MAX_TEXTO_PEGADO * 4).trim()
  if (!limpio) return { error: 'entradaVacia' }
  if (ENLACE_CORTO.test(limpio)) return { error: 'entradaEnlaceCorto' }
  const p = puntoDesdeCoordenadas(limpio) ?? puntoDesdeEnlaceGoogle(limpio)
  if (!p) return { error: 'entradaNoReconocida' }
  if (!dentroDeCostaRica(p.latitud, p.longitud)) return { error: 'geoFueraCR' }
  return { punto: { latitud: redondearCoordenada(p.latitud), longitud: redondearCoordenada(p.longitud) } }
}

/** Abre Google Maps en una búsqueda (sin llave de API: solo un enlace). */
export function urlBuscarEnGoogleMaps(consulta: string): string {
  const q = consulta.trim() || 'Costa Rica'
  return `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(q)}`
}

/** Consulta para centrar el mapa en el distrito, cantón o provincia elegidos. */
export function consultaCentroDivision(direccion: {
  provincia: string
  canton: string
  distrito?: string
}): string | null {
  const partes = [direccion.distrito, direccion.canton, direccion.provincia]
    .map((parte) => (parte ?? '').trim())
    .filter(Boolean)
  if (!partes.length) return null
  return `${partes.join(', ')}, Costa Rica`
}

export type ResultadoBusqueda = { nombre: string; latitud: number; longitud: number }

const MAX_RESULTADOS = 5

/** Política de Nominatim: máximo 1 consulta por segundo, entre búsquedas y direcciones de un punto. */
export const ESPERA_NOMINATIM_MS = 1000
let proximoTurno = 0

/** Espera hasta que se pueda hacer otra consulta y reserva ese turno. */
export async function esperarTurnoNominatim(): Promise<void> {
  const ahora = Date.now()
  const turno = Math.max(ahora, proximoTurno)
  proximoTurno = turno + ESPERA_NOMINATIM_MS
  if (turno > ahora) await new Promise((resolver) => { setTimeout(resolver, turno - ahora) })
}

/** Geocodificación de OpenStreetMap (Nominatim): una consulta por clic, solo Costa Rica. */
export function urlNominatim(consulta: string): string {
  const p = new URLSearchParams({
    q: consulta.trim(),
    format: 'jsonv2',
    countrycodes: 'cr',
    limit: String(MAX_RESULTADOS),
    'accept-language': 'es',
  })
  return `https://nominatim.openstreetmap.org/search?${p.toString()}`
}

/** Respuesta de Nominatim → lista de lugares válidos dentro de Costa Rica; descarta lo malformado. */
export function parsearResultadosNominatim(json: unknown): ResultadoBusqueda[] {
  if (!Array.isArray(json)) return []
  const salida: ResultadoBusqueda[] = []
  for (const item of json) {
    if (typeof item !== 'object' || item === null) continue
    const r = item as Record<string, unknown>
    const latitud = Number(r.lat)
    const longitud = Number(r.lon)
    const nombre = typeof r.display_name === 'string' ? r.display_name.trim() : ''
    if (!nombre || !Number.isFinite(latitud) || !Number.isFinite(longitud)) continue
    if (!dentroDeCostaRica(latitud, longitud)) continue
    salida.push({ nombre, latitud: redondearCoordenada(latitud), longitud: redondearCoordenada(longitud) })
    if (salida.length >= MAX_RESULTADOS) break
  }
  return salida
}

export type RespuestaBusqueda = { resultados: ResultadoBusqueda[] } | { error: ClaveErrorEntrada }

export async function buscarLugar(
  consulta: string,
  pedir: typeof fetch = (...args) => fetch(...args),
  senal?: AbortSignal,
): Promise<RespuestaBusqueda> {
  if (consulta.trim().length < 3) return { error: 'buscarVacio' }
  let resp: Response
  try {
    resp = await pedir(urlNominatim(consulta), { headers: { Accept: 'application/json' }, signal: senal })
  } catch {
    return { error: 'buscarError' }
  }
  if (resp.status === 429) return { error: 'buscarLimite' }
  if (!resp.ok) return { error: 'buscarError' }
  let json: unknown
  try {
    json = await resp.json()
  } catch {
    return { error: 'buscarError' }
  }
  const resultados = parsearResultadosNominatim(json)
  return resultados.length ? { resultados } : { error: 'buscarSinResultados' }
}
