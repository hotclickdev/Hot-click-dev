/**
 * Apariencia de la tienda pública (`VITE_FF_TEMAS_TIENDA`).
 *
 * CONTRATO CON EL BACKEND (a 2026-12-26 los endpoints no existen; los hacen la cuenta 1 y la cola B)
 * ─────────────────────────────────────────────────────────────────────────────────────────────────
 * Apariencia = { temaId: string | null, fondoUrl: string | null, fondoModo: 'cubrir' | 'mosaico' }
 *
 * Acordado:
 * - GET  /api/empresa/apariencia → Apariencia del negocio de la sesión. Sin nada guardado:
 *   { temaId: null, fondoUrl: null, fondoModo: 'cubrir' }.
 * - PUT  /api/empresa/apariencia, body Apariencia completa → Apariencia guardada. `null` borra el valor.
 *
 * Propuesto por el frontend (falta que el backend lo confirme):
 * - POST /api/empresa/apariencia/fondo, multipart con el campo `file` (JPG, PNG o WebP, hasta 5 MB) → la URL pública,
 *   como texto en `data` (igual que `/empresa/perfil/portada`) o como `{ fondoUrl }`. Solo sube: se aplica con el PUT.
 *   Tiene que pasar por la misma moderación de imágenes que la portada.
 * - GET  /api/tienda/{slug} suma `apariencia: Apariencia | null`. Sin eso la página pública no puede aplicar el tema.
 *
 * El servidor debe validar: `temaId` corto (a-z), `fondoUrl` solo del bucket propio y de la empresa de la sesión,
 * `fondoModo` de la lista. Todas las respuestas pueden venir envueltas en ResponseDTO.
 *
 * Aquí se vuelve a validar todo lo que llega: un tema desconocido o una URL ajena se tratan como `null`.
 *
 * DATOS SIMULADOS: solo en el servidor de desarrollo y con `VITE_APARIENCIA_SIMULADA=true`; se guardan en este
 * navegador. En una compilación de producción no existen: si el backend falla, se ve el error, nunca un guardado falso.
 */
import api from './api'
import { extractBucketPath, getOptimizedUrl } from '@/utils/imageUtils'
import { temaPorId } from '@/features/temasTienda/temas'

export type FondoModo = 'cubrir' | 'mosaico'

export type AparienciaTienda = {
  temaId: string | null
  fondoUrl: string | null
  fondoModo: FondoModo
}

export const APARIENCIA_VACIA: AparienciaTienda = { temaId: null, fondoUrl: null, fondoModo: 'cubrir' }

export const TIPOS_FONDO = ['image/jpeg', 'image/png', 'image/webp'] as const
export const MAX_BYTES_FONDO = 5 * 1024 * 1024

const RUTA = '/empresa/apariencia'
const CLAVE_SIMULADA = 'hc-apariencia-simulada'

export function aparienciaSimulada(): boolean {
  return import.meta.env.DEV && import.meta.env.VITE_APARIENCIA_SIMULADA === 'true'
}

/** Imagen elegida en este navegador (`data:image/…`): solo vale con los datos simulados. */
function esFondoSimulado(url: string): boolean {
  return aparienciaSimulada() && /^data:image\/(jpeg|png|webp);base64,[a-z0-9+/=]+$/i.test(url)
}

/** `true` solo si la URL es una imagen del almacenamiento propio. */
export function esFondoPermitido(url: unknown): url is string {
  return typeof url === 'string' && (extractBucketPath(url) !== null || esFondoSimulado(url))
}

/**
 * Dirección con la que se pinta el fondo. Siempre es `/api/img` con la clave codificada: el servidor la busca en SU bucket,
 * así que una URL de otro bucket, aunque tenga la misma forma, nunca se carga.
 */
export function srcFondo(url: string | null, ancho: number): string | null {
  if (!esFondoPermitido(url)) return null
  if (esFondoSimulado(url)) return url
  return getOptimizedUrl(url, { width: ancho, quality: 75 })
}

function objeto(valor: unknown): Record<string, unknown> | null {
  return valor !== null && typeof valor === 'object' ? valor as Record<string, unknown> : null
}

function sinEnvoltorio(valor: unknown): unknown {
  const o = objeto(valor)
  return o && 'success' in o && 'data' in o ? o.data : valor
}

/** Apariencia segura a partir de cualquier respuesta. */
export function normalizarApariencia(valor: unknown): AparienciaTienda {
  const o = objeto(sinEnvoltorio(valor))
  if (!o) return { ...APARIENCIA_VACIA }
  return {
    temaId: temaPorId(o.temaId)?.id ?? null,
    fondoUrl: esFondoPermitido(o.fondoUrl) ? o.fondoUrl : null,
    fondoModo: o.fondoModo === 'mosaico' ? 'mosaico' : 'cubrir',
  }
}

export type ErrorFondo = 'tipo' | 'peso'

export function errorArchivoFondo(file: Pick<File, 'type' | 'size'>): ErrorFondo | null {
  if (!(TIPOS_FONDO as readonly string[]).includes(file.type)) return 'tipo'
  return file.size > MAX_BYTES_FONDO ? 'peso' : null
}

function leerSimulada(): AparienciaTienda {
  try {
    return normalizarApariencia(JSON.parse(localStorage.getItem(CLAVE_SIMULADA) ?? 'null'))
  } catch {
    return { ...APARIENCIA_VACIA }
  }
}

function comoDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const lector = new FileReader()
    lector.onload = () => resolve(String(lector.result))
    lector.onerror = () => reject(lector.error ?? new Error('lectura'))
    lector.readAsDataURL(file)
  })
}

/** Apariencia de una tienda pública: la que manda el backend en `GET /tienda/{slug}` (o la simulada en desarrollo). */
export function aparienciaPublica(empresa: { apariencia?: unknown } | null): AparienciaTienda {
  if (aparienciaSimulada() && !empresa?.apariencia) return leerSimulada()
  return normalizarApariencia(empresa?.apariencia)
}

export const aparienciaTiendaService = {
  async obtener(): Promise<AparienciaTienda> {
    if (aparienciaSimulada()) return leerSimulada()
    const { data } = await api.get<unknown>(RUTA)
    return normalizarApariencia(data)
  },

  async guardar(apariencia: AparienciaTienda): Promise<AparienciaTienda> {
    const limpia = normalizarApariencia(apariencia)
    if (aparienciaSimulada()) {
      localStorage.setItem(CLAVE_SIMULADA, JSON.stringify(limpia))
      return limpia
    }
    const { data } = await api.put<unknown>(RUTA, limpia)
    return normalizarApariencia(data)
  },

  /** Sube la imagen y devuelve su URL. No cambia la tienda hasta llamar a `guardar`. */
  async subirFondo(file: File): Promise<string> {
    if (aparienciaSimulada()) return comoDataUrl(file)
    const cuerpo = new FormData()
    cuerpo.append('file', file)
    const { data } = await api.post<unknown>(`${RUTA}/fondo`, cuerpo, { headers: { 'Content-Type': 'multipart/form-data' } })
    const valor = sinEnvoltorio(data)
    const url = typeof valor === 'string' ? valor : objeto(valor)?.fondoUrl
    if (!esFondoPermitido(url)) throw new Error('El servidor no devolvió una imagen del almacenamiento propio')
    return url
  },
}
