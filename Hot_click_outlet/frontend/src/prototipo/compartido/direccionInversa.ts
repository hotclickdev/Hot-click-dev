import { cargarDivisionTerritorial } from '@/services/divisionTerritorialService'
import { PROVINCIAS_CR, cantonesDe } from '@/utils/divisionTerritorialCR'
import {
  cantonesDeCatalogo,
  distritosDeCatalogo,
  presentarCatalogo,
  sinTildes,
  type ProvinciaOficial,
} from '@/utils/divisionTerritorialOficial'
import type { PuntoBodega } from './mapaBodegaHelpers'
import { esperarTurnoNominatim } from './mapaEntradaHelpers'

/** Provincia, cantón y distrito de un punto. Cantón y distrito quedan vacíos si no hay una coincidencia segura. */
export type DireccionPunto = { provincia: string; canton: string; distrito: string }

/** Claves i18n (admin.vendedor.bodega.*) cuando no se pudo averiguar la dirección del punto. */
export type ClaveErrorDireccion = 'direccionError' | 'direccionLimite' | 'direccionSinResultados'

export type ResultadoDireccion = { direccion: DireccionPunto } | { error: ClaveErrorDireccion }

const PREFIJO_DIVISION = /^(?:provincia|canton|distrito) (?:de )?/

export function urlNominatimInverso({ latitud, longitud }: PuntoBodega): string {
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

/** «Cantón de Belén» y «Belén» son el mismo lugar. */
function claveLugar(valor: string): string {
  return sinTildes(valor).trim().replace(PREFIJO_DIVISION, '')
}

/** Primer candidato que existe en la lista oficial, escrito como en la lista; vacío si ninguno coincide. */
function oficial(candidatos: readonly unknown[], opciones: readonly string[]): string {
  for (const candidato of candidatos) {
    if (typeof candidato !== 'string') continue
    const clave = claveLugar(candidato)
    const opcion = opciones.find((item) => claveLugar(item) === clave)
    if (opcion) return opcion
  }
  return ''
}

/**
 * La ciudad suele llamarse como la cabecera del cantón. Solo sirve como distrito cuando la respuesta
 * no trae nada más preciso; si trae un lugar que no reconocemos, es mejor dejarlo vacío que adivinar.
 */
function distritoOficial(a: Record<string, unknown>, distritos: readonly string[]): string {
  const precisos = [a.city_district, a.district, a.suburb, a.town, a.village, a.hamlet].filter(Boolean)
  return oficial(precisos.length ? precisos : [a.city], distritos)
}

/** Respuesta de `reverse` de Nominatim → división oficial; null si no es una provincia de Costa Rica. */
export function parsearDireccionNominatim(
  json: unknown,
  catalogo: ProvinciaOficial[] = [],
): DireccionPunto | null {
  const address = (json as { address?: unknown } | null)?.address
  if (typeof address !== 'object' || address === null) return null
  const a = address as Record<string, unknown>
  if (a.country_code !== 'cr') return null

  const provincias = catalogo.length ? catalogo.map((item) => item.nombre) : PROVINCIAS_CR
  const provincia = oficial([a.state, a.province, a.region], provincias)
  if (!provincia) return null

  const cantones = catalogo.length ? cantonesDeCatalogo(catalogo, provincia) : cantonesDe(provincia)
  const canton = oficial(a.county ? [a.county] : [a.municipality, a.city, a.town], cantones)
  const distrito = canton ? distritoOficial(a, distritosDeCatalogo(catalogo, provincia, canton)) : ''
  return { provincia, canton, distrito }
}

async function catalogoOVacio(): Promise<ProvinciaOficial[]> {
  try {
    return presentarCatalogo(await cargarDivisionTerritorial())
  } catch {
    // Sin catálogo del IGN se completan provincia y cantón con la lista local.
    return []
  }
}

/** Averigua provincia, cantón y distrito de un punto con OpenStreetMap (Nominatim). */
export async function direccionDePunto(
  punto: PuntoBodega,
  senal?: AbortSignal,
  pedir: typeof fetch = (...args) => fetch(...args),
): Promise<ResultadoDireccion> {
  const catalogo = await catalogoOVacio()
  await esperarTurnoNominatim()
  if (senal?.aborted) return { error: 'direccionError' }
  try {
    const resp = await pedir(urlNominatimInverso(punto), { headers: { Accept: 'application/json' }, signal: senal })
    if (resp.status === 429) return { error: 'direccionLimite' }
    if (!resp.ok) return { error: 'direccionError' }
    const direccion = parsearDireccionNominatim(await resp.json(), catalogo)
    return direccion ? { direccion } : { error: 'direccionSinResultados' }
  } catch {
    return { error: 'direccionError' }
  }
}
