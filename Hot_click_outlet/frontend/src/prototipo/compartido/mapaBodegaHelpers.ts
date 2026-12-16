/** Centro de Costa Rica para abrir el mapa cuando la bodega todavía no tiene punto. */
export const CENTRO_COSTA_RICA: readonly [number, number] = [9.7489, -83.7534]
export const ZOOM_PAIS = 8
export const ZOOM_PUNTO = 17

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

/** Redondea a 6 decimales (≈ 0,1 m): suficiente y cabe en la columna DECIMAL(10,8)/(11,8) de la bodega. */
export function redondearCoordenada(valor: number): number {
  return Math.round(valor * 1e6) / 1e6
}

export function dentroDeCostaRica(latitud: number, longitud: number): boolean {
  return latitud >= LIMITES_CR.latMin && latitud <= LIMITES_CR.latMax
    && longitud >= LIMITES_CR.lngMin && longitud <= LIMITES_CR.lngMax
}

/** Acepta coma o punto decimal. Devuelve null si no es un número finito. */
export function leerCoordenada(texto: string): number | null {
  const limpio = texto.trim().replace(',', '.')
  if (!limpio || !/^-?\d+(\.\d+)?$/.test(limpio)) return null
  const n = Number(limpio)
  return Number.isFinite(n) ? n : null
}

/** Punto válido dentro de Costa Rica, o null. */
export function puntoDesdeTexto(latitud: string, longitud: string): PuntoBodega | null {
  const lat = leerCoordenada(latitud)
  const lng = leerCoordenada(longitud)
  if (lat == null || lng == null || !dentroDeCostaRica(lat, lng)) return null
  return { latitud: redondearCoordenada(lat), longitud: redondearCoordenada(lng) }
}

/** Código de `GeolocationPositionError` → clave i18n del mensaje. */
export function claveErrorGeolocalizacion(codigo: number | undefined): ClaveErrorUbicacion {
  if (codigo === 1) return 'geoDenegado'
  if (codigo === 2) return 'geoNoDisponible'
  if (codigo === 3) return 'geoTiempo'
  return 'geoDesconocido'
}
