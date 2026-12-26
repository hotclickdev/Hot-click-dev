/**
 * Apariencia de la tienda pública (`VITE_FF_TEMAS_TIENDA`): imagen de fondo y cómo se acomoda. Ya no hay temas: la
 * tienda tiene UN solo diseño. Colores, logo, nombre y patrón van por `PUT /empresa/perfil`, no por aquí.
 *
 * CONTRATO CON EL BACKEND (en master desde #999)
 * ─────────────────────────────────────────────────────────────────────────────────────────────────
 * Apariencia = { temaId: string | null, fondoUrl: string | null, fondoModo: 'cubrir' | 'mosaico' }
 *
 * El panel ya no elige tema: `guardar` envía siempre `temaId: null` (el backend lo acepta, `TemaTienda.normalizar`),
 * así un tema viejo guardado antes de este cambio deja de aplicarse. Lo que llegue en `temaId` se ignora.
 *
 * - GET  /api/empresa/apariencia → Apariencia del negocio de la sesión, más `fondoRechazado: boolean` (solo lectura;
 *   `fondoEnRevision` es true solo si está pendiente). Con el interruptor del backend apagado, vacía.
 * - PUT  /api/empresa/apariencia, body Apariencia → Apariencia guardada. `null` borra el valor.
 * - POST /api/empresa/apariencia/fondo, multipart con el campo `file` (JPG, PNG o WebP, hasta 5 MB) → { fondoUrl }.
 *   Solo sube: se aplica con el PUT.
 * - GET  /api/tienda/{slug} suma `apariencia`. Sin ese campo la tienda se ve como siempre.
 *
 * Si la moderación deja la imagen en revisión, `fondoUrl` es /api/public/imagenes/{uuid}: se guarda igual, pero no se
 * pinta hasta que un administrador la apruebe. Todas las respuestas pueden venir envueltas en ResponseDTO.
 *
 * Aquí se vuelve a validar todo lo que llega: una URL ajena se trata como `null`.
 *
 * DATOS SIMULADOS: solo en el servidor de desarrollo y con `VITE_APARIENCIA_SIMULADA=true`; se guardan en este
 * navegador. En una compilación de producción no existen: si el backend falla, se ve el error, nunca un guardado falso.
 */
import api from './api'
import { extractBucketPath, getOptimizedUrl } from '@/utils/imageUtils'

export type FondoModo = 'cubrir' | 'mosaico'

export type AparienciaTienda = {
  fondoUrl: string | null
  fondoModo: FondoModo
  /** Solo lectura: el servidor rechazó la imagen guardada. No se envía al guardar; solo la usa el panel del dueño. */
  fondoRechazado?: boolean
}

export const APARIENCIA_VACIA: AparienciaTienda = { fondoUrl: null, fondoModo: 'cubrir' }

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

/** Imagen subida que espera a un administrador. */
export function fondoEnRevision(url: unknown): boolean {
  return typeof url === 'string' && /^\/api\/public\/imagenes\/[0-9a-f-]{36}$/i.test(url)
}

/** `true` solo si la URL es una imagen del almacenamiento propio, aprobada o en revisión. */
export function esFondoPermitido(url: unknown): url is string {
  return typeof url === 'string' && (extractBucketPath(url) !== null || fondoEnRevision(url) || esFondoSimulado(url))
}

/**
 * Dirección con la que se pinta el fondo. Siempre es `/api/img` con la clave codificada: el servidor la busca en SU bucket,
 * así que una URL de otro bucket, aunque tenga la misma forma, nunca se carga.
 */
export function srcFondo(url: string | null, ancho: number): string | null {
  if (!esFondoPermitido(url) || fondoEnRevision(url)) return null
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
    fondoUrl: esFondoPermitido(o.fondoUrl) ? o.fondoUrl : null,
    fondoModo: o.fondoModo === 'mosaico' ? 'mosaico' : 'cubrir',
    ...(o.fondoRechazado === true && esFondoPermitido(o.fondoUrl) ? { fondoRechazado: true } : {}),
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
    const { fondoUrl, fondoModo } = normalizarApariencia(apariencia)
    const limpia: AparienciaTienda = { fondoUrl, fondoModo }
    if (aparienciaSimulada()) {
      localStorage.setItem(CLAVE_SIMULADA, JSON.stringify(limpia))
      return limpia
    }
    const { data } = await api.put<unknown>(RUTA, { temaId: null, ...limpia })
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
