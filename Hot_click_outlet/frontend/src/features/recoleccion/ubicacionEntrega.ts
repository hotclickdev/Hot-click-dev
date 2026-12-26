import { puntoDesdeEnlaceGoogle, urlGoogleMaps, type PuntoMapa } from '@/utils/mapaGoogle'

/** Prefijo del texto derivado que cumple la validación del backend (dirección no vacía). */
export const PREFIJO_UBICACION_MAPA = 'Ubicación en mapa: '
const SEPARADOR_REFERENCIAS = ' | Referencias: '
const MAX_DIRECCION = 500

const COORDENADAS_SUELTAS = /^(-?\d{1,3}\.\d+)\s*[,;\s]\s*(-?\d{1,3}\.\d+)$/

/** Coordenadas finitas dentro de rango geográfico. */
export function coordenadasValidas(latitud: number, longitud: number): boolean {
  return Number.isFinite(latitud) && Number.isFinite(longitud)
    && latitud >= -90 && latitud <= 90 && longitud >= -180 && longitud <= 180
}

/** Enlace de Waze para navegar al punto. Null si las coordenadas no son válidas. */
export function urlWaze(latitud: number, longitud: number): string | null {
  if (!coordenadasValidas(latitud, longitud)) return null
  return `https://waze.com/ul?ll=${latitud},${longitud}&navigate=yes`
}

/** Enlace de Google Maps validado. Null si las coordenadas no son válidas. */
export function urlGoogleEntrega(latitud: number, longitud: number): string | null {
  if (!coordenadasValidas(latitud, longitud)) return null
  return urlGoogleMaps(latitud, longitud)
}

function decodificar(texto: string): string {
  try {
    return decodeURIComponent(texto)
  } catch {
    // %xx mal formado: se usa el texto tal cual (no es un error para el usuario).
    return texto
  }
}

/** Lee un punto de: enlace de Google Maps, enlace de Waze (ll=lat,lng) o coordenadas «lat, lng». */
export function puntoDesdeTexto(texto: string): PuntoMapa | null {
  const limpio = decodificar(texto.trim())
  if (!limpio) return null
  const suelto = limpio.match(COORDENADAS_SUELTAS)
  const punto = suelto
    ? { latitud: Number(suelto[1]), longitud: Number(suelto[2]) }
    : puntoDesdeEnlaceGoogle(limpio)
  if (!punto || !coordenadasValidas(punto.latitud, punto.longitud)) return null
  return punto
}

/** Con punto en el mapa la dirección escrita pasa a ser opcional («Referencias para llegar»). */
export function direccionEntregaObligatoria(punto: PuntoMapa | null): boolean {
  return punto === null
}

/**
 * Texto que viaja en `direccionEntrega`. Sin punto: la dirección escrita. Con punto: texto derivado con el
 * enlace de Google Maps (el backend aún exige una dirección no vacía) y las referencias si las hay.
 */
export function direccionEntregaParaEnviar(punto: PuntoMapa | null, referencias: string): string {
  const refs = referencias.trim()
  if (!punto) return refs.slice(0, MAX_DIRECCION)
  const enlace = urlGoogleEntrega(punto.latitud, punto.longitud)
  if (!enlace) return refs.slice(0, MAX_DIRECCION)
  const base = `${PREFIJO_UBICACION_MAPA}${enlace}`
  if (!refs) return base
  return `${base}${SEPARADOR_REFERENCIAS}${refs}`.slice(0, MAX_DIRECCION)
}

export type EntregaInterpretada = { punto: PuntoMapa | null; referencias: string }

/** Inverso de `direccionEntregaParaEnviar`, para mostrar la entrega en la lista. */
export function interpretarDireccionEntrega(direccion: string): EntregaInterpretada {
  const texto = (direccion ?? '').trim()
  if (!texto.startsWith(PREFIJO_UBICACION_MAPA)) return { punto: null, referencias: texto }
  const resto = texto.slice(PREFIJO_UBICACION_MAPA.length)
  const corte = resto.indexOf(SEPARADOR_REFERENCIAS)
  const enlace = corte === -1 ? resto : resto.slice(0, corte)
  const referencias = corte === -1 ? '' : resto.slice(corte + SEPARADOR_REFERENCIAS.length).trim()
  const punto = puntoDesdeEnlaceGoogle(enlace)
  if (!punto || !coordenadasValidas(punto.latitud, punto.longitud)) return { punto: null, referencias: texto }
  return { punto, referencias }
}
