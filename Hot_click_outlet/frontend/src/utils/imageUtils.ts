// Image utility — dos modos:
//
// 1. PROXY (default): las imágenes del bucket propio van por /api/img con resize
//    en el servidor (Thumbnailator). El proxy devuelve JPEG comprimido al tamaño real mostrado.
//    Reconoce tres formatos de URL pública del bucket:
//      - OCI Object Storage: https://objectstorage.<region>.oraclecloud.com/n/<ns>/b/<bucket>/o/<key>
//      - AWS S3:             https://<bucket>.s3.<region>.amazonaws.com/<key>
//      - Supabase (legado):  https://<x>.supabase.co/storage/v1/object/public/HOT_CLICK/<key>
//    El backend arma la URL con SU bucket configurado (aws.s3.public-url) y solo la key que
//    mandamos: una URL de otro bucket da 404 en el proxy y la imagen cae a la URL original.
//
// 2. SUPABASE TRANSFORMS (TRANSFORMS_ENABLED=true): usa la API de Supabase
//    Image Transformation (requiere Supabase Pro) para WebP on-the-fly.

const TRANSFORMS_ENABLED = false   // true solo con Supabase Pro
const PROXY_ENABLED      = true    // proxy Spring Boot con Thumbnailator

const STORAGE_SEGMENT = '/storage/v1/object/public/'
const RENDER_SEGMENT  = '/storage/v1/render/image/public/'

// Prefijo del bucket esperado en las URLs de Supabase
const SUPABASE_BUCKET = 'HOT_CLICK/'

const OCI_URL = /^https:\/\/objectstorage\.[a-z0-9-]+\.oraclecloud\.com\/n\/[^/]+\/b\/[^/]+\/o\/(.+)$/i
const S3_URL  = /^https:\/\/[a-z0-9.-]+\.s3[.-]([a-z0-9-]+\.)?amazonaws\.com\/(.+)$/i

/**
 * Anchos que sirve /api/img (el backend redondea hacia arriba a esta lista:
 * `ImageProxyPaths.ANCHOS`). Pedir otros no sirve de nada y ensucia la caché.
 */
export const ANCHOS_PROXY = [80, 160, 240, 320, 480, 640, 800, 960, 1200] as const

export type OptimizeOpts = {
  width?: number
  height?: number
  quality?: number
}

function normalizeUrl(url?: string | null) {
  if (!url) return url
  const idx = url.indexOf(RENDER_SEGMENT)
  if (idx !== -1) {
    let path = url.substring(idx + RENDER_SEGMENT.length)
    const qIdx = path.indexOf('?')
    if (qIdx !== -1) path = path.substring(0, qIdx)
    return url.substring(0, idx) + STORAGE_SEGMENT + path
  }
  return url
}

function sinQuery(path: string) {
  const corte = path.search(/[?#]/)
  return corte === -1 ? path : path.substring(0, corte)
}

function decodificar(path: string): string | null {
  try {
    return decodeURIComponent(path)
  } catch {
    return null
  }
}

/** Misma regla que `ImageProxyPaths.esSeguro` del backend: si no la pasa, ni se intenta el proxy. */
function keySegura(key: string | null): key is string {
  if (!key || key.length > 300) return false
  if (key.includes('..') || key.startsWith('/') || /[\\:?#@%\s]/.test(key)) return false
  return true
}

/**
 * Extrae la key dentro del bucket desde la URL pública (OCI, S3 o Supabase).
 * Ej: "https://objectstorage.us-ashburn-1.oraclecloud.com/n/ns/b/hotclick-media/o/productos/abc.jpg"
 *     → "productos/abc.jpg"
 *     "https://xxx.supabase.co/storage/v1/object/public/HOT_CLICK/productos/abc.jpg"
 *     → "HOT_CLICK/productos/abc.jpg"
 * Retorna null si la URL no es de un bucket reconocido.
 */
export function extractBucketPath(url?: string | null): string | null {
  if (!url) return null
  const normalized = normalizeUrl(url)
  if (!normalized) return null

  const oci = OCI_URL.exec(normalized)
  if (oci) {
    const key = decodificar(sinQuery(oci[1]))
    return keySegura(key) ? key : null
  }
  const s3 = S3_URL.exec(normalized)
  if (s3) {
    const key = decodificar(sinQuery(s3[2]))
    return keySegura(key) ? key : null
  }

  const idx = normalized.indexOf(STORAGE_SEGMENT)
  if (idx === -1) return null
  const path = sinQuery(normalized.substring(idx + STORAGE_SEGMENT.length))
  if (!path.startsWith(SUPABASE_BUCKET)) return null
  return keySegura(path) ? path : null
}

function proxyUrl(path: string, { width, height, quality = 82 }: OptimizeOpts) {
  const params = new URLSearchParams({ p: path, q: String(quality) })
  if (width)  params.set('w', String(width))
  if (height) params.set('h', String(height))
  return `/api/img?${params.toString()}`
}

/**
 * Devuelve una URL optimizada para mostrar la imagen.
 *
 * - Con PROXY_ENABLED: /api/img?p=<key>&w=N&h=N&q=N
 * - Con TRANSFORMS_ENABLED: URL de Supabase Image Transformation (Pro)
 * - Sin ninguno: URL original
 */
export function getOptimizedUrl(url?: string | null, { width, height, quality = 82 }: OptimizeOpts = {}) {
  if (!url) return ''

  if (PROXY_ENABLED) {
    const path = extractBucketPath(url)
    if (path) return proxyUrl(path, { width, height, quality })
    // Si no es del bucket propio, devolvemos la URL original
    return url
  }

  if (!TRANSFORMS_ENABLED) return normalizeUrl(url) ?? ''

  const normalized = normalizeUrl(url)
  if (!normalized?.includes(STORAGE_SEGMENT)) return normalized ?? ''
  const renderUrl = normalized.replace(STORAGE_SEGMENT, RENDER_SEGMENT)
  const params = new URLSearchParams({ quality: String(quality), format: 'webp' })
  if (width)  params.set('width',  String(width))
  if (height) params.set('height', String(height))
  return `${renderUrl}?${params.toString()}`
}

export type ImagenResponsive = {
  src: string
  srcSet?: string
}

/**
 * `src` + `srcSet` (descriptores `w`) para un <img> con `sizes`. El navegador elige el ancho
 * según el tamaño mostrado y la densidad de pantalla. `src` (fallback sin srcset) usa el
 * ancho mayor de la lista. Si la URL no es del bucket propio, devuelve la original sin srcSet.
 */
export function getResponsiveImage(
  url: string | null | undefined,
  anchos: readonly number[],
  quality = 80,
): ImagenResponsive {
  if (!url) return { src: '' }
  const path = PROXY_ENABLED ? extractBucketPath(url) : null
  const lista = [...new Set(anchos.filter((a) => a > 0))].sort((a, b) => a - b)
  if (!path || lista.length === 0) return { src: url }
  return {
    src: proxyUrl(path, { width: lista.at(-1), quality }),
    srcSet: lista.map((a) => `${proxyUrl(path, { width: a, quality })} ${a}w`).join(', '),
  }
}

// ── Miniaturas (dos tamaños) ──────────────────────────────────────────────────────────────

const UNSPLASH_HOST = 'images.unsplash.com'
/** Ancho de la miniatura WebP que genera el navegador al subir (`MAX_LADO_MINIATURA`). */
export const ANCHO_MINIATURA = 480
const SUFIJO_MINIATURA = '_t.webp'
/** Solo las fotos de producto en WebP tienen miniatura (`ImageModerationService` guarda `<clave>_t.webp` solo para `productos/<uuid>.webp`). */
const CLAVE_CON_MINIATURA = /^productos\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.webp$/i

/**
 * Fotos JPG/PNG (antiguas, o nuevas de un navegador sin WebP, capturas e importaciones): solo tienen miniatura después
 * de correr `scripts/miniaturas-fotos-antiguas.sh`, que hay que repetir de vez en cuando.
 */
const CLAVE_ANTIGUA = /^productos\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(?:jpe?g|png)$/i

/** Apagado por defecto: encenderlo sin haber generado las miniaturas solo suma un pedido fallido por foto. */
function tieneMiniatura(key: string): boolean {
  if (CLAVE_CON_MINIATURA.test(key)) return true
  return import.meta.env.VITE_FF_MINIATURAS_ANTIGUAS === 'true' && CLAVE_ANTIGUA.test(key)
}

/**
 * Miniatura por convención de nombre para una foto del bucket: `<clave>.<ext>` → `<clave>_t.webp`.
 * Devuelve `null` si la URL no es del bucket propio o la foto no tiene miniatura (las antiguas JPG/PNG, salvo con
 * `VITE_FF_MINIATURAS_ANTIGUAS`). Conserva la URL pública directa (el bucket está en la CSP); no pasa por /api/img.
 */
export function urlMiniaturaBucket(url?: string | null): string | null {
  if (!url) return null
  const key = extractBucketPath(url)
  if (!key || !tieneMiniatura(key)) return null
  const corte = url.search(/[?#]/)
  const base = corte === -1 ? url : url.substring(0, corte)
  const resto = corte === -1 ? '' : url.substring(corte)
  const extension = /\.(?:webp|jpe?g|png)$/i.exec(base)
  if (!extension) return null
  return base.slice(0, extension.index) + SUFIJO_MINIATURA + resto
}

/**
 * URL liviana de una foto para tarjetas y listados:
 *  - Unsplash: añade `fm=webp&w=<ancho>&q=70&auto=format&fit=crop` (sin pisar parámetros que ya tenga).
 *  - Bucket de HotClick (foto WebP): la miniatura por convención; si no existe, quien la usa cae a la original con
 *    `onError` (ver `ImagenLiviana`).
 *  - Cualquier otra URL, o una foto antigua del bucket: la misma URL.
 */
export function urlMiniatura(url: string | null | undefined, ancho: number = ANCHO_MINIATURA): string {
  if (!url) return ''
  try {
    const u = new URL(url)
    if (u.protocol === 'https:' && u.hostname === UNSPLASH_HOST) {
      const defecto: Array<[string, string]> = [['fm', 'webp'], ['w', String(ancho)], ['q', '70'], ['auto', 'format'], ['fit', 'crop']]
      for (const [k, v] of defecto) if (!u.searchParams.has(k)) u.searchParams.set(k, v)
      return u.toString()
    }
  } catch {
    return url
  }
  return urlMiniaturaBucket(url) ?? url
}

/** `src` y `srcSet` para unsplash en varios anchos (mismo criterio que `urlMiniatura`). */
export function srcSetUnsplash(url: string, anchos: readonly number[]): string | undefined {
  try {
    if (new URL(url).hostname !== UNSPLASH_HOST) return undefined
  } catch {
    return undefined
  }
  return [...new Set(anchos)].sort((a, b) => a - b).map((a) => {
    const u = new URL(url)
    u.searchParams.set('w', String(a))
    for (const [k, v] of [['fm', 'webp'], ['q', '70'], ['auto', 'format'], ['fit', 'crop']] as const) {
      if (!u.searchParams.has(k)) u.searchParams.set(k, v)
    }
    return `${u.toString()} ${a}w`
  }).join(', ')
}
