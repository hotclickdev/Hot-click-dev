import { sinTildes } from '@/utils/divisionTerritorialOficial'

/** Centro de Costa Rica para abrir el mapa cuando la bodega todavía no tiene punto. */
export const CENTRO_COSTA_RICA: readonly [number, number] = [9.7489, -83.7534]
export const ZOOM_PAIS = 8
export const ZOOM_REGION = 11
export const ZOOM_PUNTO = 17

const CENTROS_PROVINCIA: Record<string, readonly [number, number]> = {
  'san jose': [9.6, -83.75],
  alajuela: [10.4, -84.5],
  cartago: [9.8, -83.9],
  heredia: [10.35, -84.05],
  guanacaste: [10.5, -85.4],
  puntarenas: [9.6, -84.5],
  limon: [9.9, -83.3],
}

/** Centro aproximado de una provincia para mover el mapa al elegirla (sin red). */
export function centroProvincia(provincia: string): readonly [number, number] | null {
  const clave = sinTildes(provincia.trim()).replace(/\s+/g, ' ')
  return CENTROS_PROVINCIA[clave] ?? null
}

/** Caja que contiene a Costa Rica (con margen en el mar): fuera de ella el punto casi seguro es un error. */
const LIMITES_CR = { latMin: 5.3, latMax: 11.4, lngMin: -87.3, lngMax: -82.4 }

export type PuntoBodega = { latitud: number; longitud: number }

export type ClaveErrorUbicacion =
  | 'geoNoSoportado'
  | 'geoInseguro'
  | 'geoDenegado'
  | 'geoNoDisponible'
  | 'geoTiempo'
  | 'geoDesconocido'
  | 'geoFueraCR'

/** Redondea a 6 decimales (≈ 0,1 m): suficiente y cabe en la columna DECIMAL(10,8)/(11,8) de la bodega. */
export function redondearCoordenada(valor: number): number {
  return Math.round(valor * 1e6) / 1e6
}

export function dentroDeCostaRica(latitud: number, longitud: number): boolean {
  return latitud >= LIMITES_CR.latMin && latitud <= LIMITES_CR.latMax
    && longitud >= LIMITES_CR.lngMin && longitud <= LIMITES_CR.lngMax
}

/** Código de `GeolocationPositionError` → clave i18n del mensaje. */
export function claveErrorGeolocalizacion(codigo: number | undefined): ClaveErrorUbicacion {
  if (codigo === 1) return 'geoDenegado'
  if (codigo === 2) return 'geoNoDisponible'
  if (codigo === 3) return 'geoTiempo'
  return 'geoDesconocido'
}

/** Texto del buscador del mapa: conserva lo editado por el usuario; si no, usa la sugerencia. */
export function consultaBuscador(consulta: string, editada: boolean, sugerencia?: string): string {
  return editada ? consulta : (sugerencia ?? '')
}

export type ResultadoPosicion = { punto: PuntoBodega } | { error: ClaveErrorUbicacion }

function pedirPosicion(geo: Geolocation, opciones: PositionOptions): Promise<GeolocationPosition> {
  return new Promise((resolve, reject) => { geo.getCurrentPosition(resolve, reject, opciones) })
}

/**
 * Pide la ubicación actual. Primero con precisión alta (GPS) y, si el navegador no la puede dar
 * (típico en computadoras sin GPS: error 2 o tiempo agotado), reintenta con precisión normal.
 */
export async function obtenerUbicacionActual(
  geo: Geolocation | undefined = typeof navigator === 'undefined' ? undefined : navigator.geolocation,
  seguro: boolean = typeof window === 'undefined' ? true : window.isSecureContext,
): Promise<ResultadoPosicion> {
  if (!seguro) return { error: 'geoInseguro' }
  if (!geo) return { error: 'geoNoSoportado' }
  let pos: GeolocationPosition
  try {
    pos = await pedirPosicion(geo, { enableHighAccuracy: true, timeout: 10000, maximumAge: 60000 })
  } catch (primero) {
    const codigo = (primero as { code?: number }).code
    if (codigo === 1 || codigo === undefined) return { error: claveErrorGeolocalizacion(codigo) }
    try {
      pos = await pedirPosicion(geo, { enableHighAccuracy: false, timeout: 15000, maximumAge: 300000 })
    } catch (segundo) {
      return { error: claveErrorGeolocalizacion((segundo as { code?: number }).code) }
    }
  }
  const { latitude, longitude } = pos.coords
  if (!dentroDeCostaRica(latitude, longitude)) return { error: 'geoFueraCR' }
  return { punto: { latitud: redondearCoordenada(latitude), longitud: redondearCoordenada(longitude) } }
}
