import { puntoDesdeEnlaceGoogle } from '@/utils/mapaGoogle'
import { PROVINCIAS_CR, cantonesDe } from '@/utils/divisionTerritorialCR'
import {
  cantonesDeCatalogo,
  distritosDeCatalogo,
  sinTildes,
  type ProvinciaOficial,
} from '@/utils/divisionTerritorialOficial'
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

export type ResultadoBusqueda = { nombre: string; latitud: number; longitud: number }

const MAX_RESULTADOS = 5

/** Política de uso de Nominatim: como máximo una consulta por segundo entre búsquedas y direcciones inversas. */
export const ESPERA_NOMINATIM_MS = 1000
let ultimaConsultaNominatim = 0

/** Reserva un turno de consulta a Nominatim; `false` si todavía no pasó el segundo de espera. */
export function reservarConsultaNominatim(ahora: number = Date.now()): boolean {
  if (ahora - ultimaConsultaNominatim < ESPERA_NOMINATIM_MS) return false
  ultimaConsultaNominatim = ahora
  return true
}

/** Solo para pruebas: vuelve a permitir una consulta inmediata. */
export function reiniciarPoliticaNominatim(): void {
  ultimaConsultaNominatim = 0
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

export type DireccionNominatim = {
  provincia: string
  canton: string
  distrito: string
}

export type ClaveErrorReverso =
  | 'reversoError'
  | 'reversoLimite'
  | 'reversoSinResultados'
  | 'geoFueraCR'

export type ResultadoReverso = { direccion: DireccionNominatim } | { error: ClaveErrorReverso }

/** Dirección inversa de Nominatim (OSM): coordenada → provincia, cantón y distrito de Costa Rica. */
export function urlNominatimInverso(latitud: number, longitud: number): string {
  const p = new URLSearchParams({
    lat: String(latitud),
    lon: String(longitud),
    format: 'jsonv2',
    addressdetails: '1',
    zoom: '18',
    'accept-language': 'es',
  })
  return `https://nominatim.openstreetmap.org/reverse?${p.toString()}`
}

function limpiarPrefijo(valor: string): string {
  return valor.trim().replace(/^(?:provincia|cant[oó]n|distrito)\s+(?:de\s+)?/i, '').trim()
}

function normalizarLugar(valor: string): string {
  return sinTildes(limpiarPrefijo(valor)).replace(/\s+/g, ' ').trim()
}

function buscarCoincidencia(candidatos: readonly unknown[], opciones: readonly string[]): string | null {
  const mapa = new Map(opciones.map((opcion) => [normalizarLugar(opcion), opcion]))
  for (const candidato of candidatos) {
    if (typeof candidato !== 'string') continue
    const normalizado = normalizarLugar(candidato)
    if (!normalizado) continue
    const encontrada = mapa.get(normalizado)
    if (encontrada) return encontrada
  }
  return null
}

function primerDistrito(candidatos: readonly unknown[], canton: string, provincia: string): string {
  const claveCanton = normalizarLugar(canton)
  if (!claveCanton) return ''
  const claveProvincia = normalizarLugar(provincia)
  for (const candidato of candidatos) {
    if (typeof candidato !== 'string') continue
    const limpio = limpiarPrefijo(candidato)
    const normalizado = normalizarLugar(limpio)
    if (!normalizado || normalizado === claveCanton || normalizado === claveProvincia) continue
    return limpio
  }
  return ''
}

function distritoDesdeDisplay(partesDisplay: readonly string[], canton: string, provincia: string): string {
  const claveCanton = normalizarLugar(canton)
  if (!claveCanton) return ''
  const claves = new Set([claveCanton, normalizarLugar(provincia)])
  const indiceCanton = partesDisplay.findIndex((parte) => normalizarLugar(parte) === claveCanton)
  const inicio = indiceCanton >= 0 ? indiceCanton - 1 : partesDisplay.length - 1
  for (let i = inicio; i >= 0; i--) {
    const limpio = limpiarPrefijo(partesDisplay[i] ?? '')
    const normalizado = normalizarLugar(limpio)
    if (!normalizado || claves.has(normalizado) || /^\d{4,5}$/.test(normalizado)) continue
    return limpio
  }
  return ''
}

/** Respuesta de `reverse` de Nominatim → provincia, cantón y distrito válidos para el formulario. */
export function parsearDireccionNominatim(
  json: unknown,
  catalogo: readonly ProvinciaOficial[] = [],
): DireccionNominatim | null {
  if (typeof json !== 'object' || json === null) return null
  const raiz = json as Record<string, unknown>
  const direccion = raiz.address
  if (typeof direccion !== 'object' || direccion === null) return null
  const datos = direccion as Record<string, unknown>
  if (typeof datos.country_code === 'string' && datos.country_code.toLowerCase() !== 'cr') return null

  const display = typeof raiz.display_name === 'string' ? raiz.display_name : ''
  const partesDisplay = display.split(',').map((parte) => parte.trim()).filter(Boolean)
  const provincias = catalogo.length ? catalogo.map((provincia) => provincia.nombre) : [...PROVINCIAS_CR]
  const provincia = buscarCoincidencia(
    [datos.state, datos.province, datos.region, ...partesDisplay],
    provincias,
  )
  if (!provincia) return null

  let cantones = catalogo.length ? cantonesDeCatalogo([...catalogo], provincia) : []
  if (!cantones.length) cantones = [...cantonesDe(provincia)]
  const canton = buscarCoincidencia(
    [datos.county, datos.municipality, datos.city, ...partesDisplay],
    cantones,
  ) ?? ''

  let distritos: string[] = []
  if (catalogo.length && canton) distritos = distritosDeCatalogo([...catalogo], provincia, canton)
  const candidatosDistrito = [
    datos.city_district, datos.district, datos.city, datos.town, datos.village,
    datos.suburb, datos.neighbourhood, datos.hamlet, datos.quarter,
  ]
  const distrito = distritos.length
    ? (buscarCoincidencia([...candidatosDistrito, ...partesDisplay], distritos) ?? '')
    : primerDistrito(candidatosDistrito, canton, provincia)
      || distritoDesdeDisplay(partesDisplay, canton, provincia)

  return { provincia, canton, distrito }
}

export async function invertirUbicacion(
  latitud: number,
  longitud: number,
  pedir: typeof fetch = (...args) => fetch(...args),
  senal?: AbortSignal,
  catalogo: readonly ProvinciaOficial[] = [],
): Promise<ResultadoReverso> {
  if (!dentroDeCostaRica(latitud, longitud)) return { error: 'geoFueraCR' }
  let resp: Response
  try {
    resp = await pedir(urlNominatimInverso(latitud, longitud), {
      headers: { Accept: 'application/json' },
      signal: senal,
    })
  } catch {
    return { error: 'reversoError' }
  }
  if (resp.status === 429) return { error: 'reversoLimite' }
  if (!resp.ok) return { error: 'reversoError' }
  let json: unknown
  try {
    json = await resp.json()
  } catch {
    return { error: 'reversoError' }
  }
  const direccion = parsearDireccionNominatim(json, catalogo)
  return direccion ? { direccion } : { error: 'reversoSinResultados' }
}
