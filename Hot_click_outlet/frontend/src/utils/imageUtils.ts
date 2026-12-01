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
    src: proxyUrl(path, { width: lista[lista.length - 1], quality }),
    srcSet: lista.map((a) => `${proxyUrl(path, { width: a, quality })} ${a}w`).join(', '),
  }
}
