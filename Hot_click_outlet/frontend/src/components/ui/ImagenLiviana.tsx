import { useState, type ImgHTMLAttributes } from 'react'
import { ANCHO_MINIATURA, extractBucketPath, getResponsiveImage, srcSetUnsplash, urlMiniaturaBucket } from '@/utils/imageUtils'

type ImagenLivianaProps = Omit<ImgHTMLAttributes<HTMLImageElement>, 'src' | 'srcSet' | 'sizes'> & {
  /** URL pública cruda (bucket OCI/S3, Unsplash u otra) tal como viene del API. */
  src: string
  /** Anchos candidatos en px para el srcset (ver `ANCHOS_PROXY`). */
  anchos: readonly number[]
  /** Ancho mostrado, para que el navegador elija del srcset (p. ej. "(min-width: 768px) 25vw, 50vw"). */
  sizes: string
  quality?: number
  /** Logos: el proxy devuelve JPEG y un PNG o WebP transparente quedaría con fondo negro; esos van con la original. */
  conTransparencia?: boolean
}

type Etapa = { src: string; srcSet?: string }

/** Hasta este ancho (cuadros de 80 px o menos, pantallas densas incluidas) la miniatura de 480 px sobra: gana el proxy. */
const ANCHO_CHICO = 240
const ES_JPEG = /\.jpe?g$/i

/**
 * Versiones de la imagen, de más liviana a más segura; cada fallo pasa a la siguiente una sola vez:
 *  - Miniatura WebP guardada junto a la foto (480 px) + variantes más grandes del proxy. Solo fotos subidas en WebP.
 *  - Proxy /api/img con el ancho mostrado (fotos antiguas del bucket o miniatura inexistente). En cuadros chicos va
 *    antes que la miniatura (N-015: 46 px cargaban cientos de px de más).
 *  - La URL original, para no dejar la tarjeta sin foto.
 * Unsplash va directo en WebP con srcset; cualquier otra URL se usa tal cual.
 */
function etapasDe(src: string, anchos: readonly number[], quality: number, conTransparencia: boolean): Etapa[] {
  const original: Etapa = { src }
  const clave = extractBucketPath(src)
  if (clave === null) return [{ src, srcSet: srcSetUnsplash(src, anchos) }]
  const url = urlMiniaturaBucket(src)
  // La miniatura es WebP y conserva la transparencia; el proxy no.
  if (conTransparencia && !ES_JPEG.test(clave)) return url ? [{ src: url }, original] : [original]

  const proxy = getResponsiveImage(src, anchos, quality)
  if (url === null) return [proxy, original]

  // ≤ 480 px sale de la miniatura; los anchos mayores (pantallas densas) del proxy.
  const mayores = anchos.filter((a) => a > ANCHO_MINIATURA)
  const grandes = mayores.length > 0 ? getResponsiveImage(src, mayores, quality).srcSet : undefined
  const miniatura: Etapa = { src: url, srcSet: [`${url} ${ANCHO_MINIATURA}w`, grandes].filter(Boolean).join(', ') }
  return Math.max(...anchos) <= ANCHO_CHICO ? [proxy, miniatura, original] : [miniatura, proxy, original]
}

export default function ImagenLiviana({
  src, anchos, sizes, alt = '', quality = 80, conTransparencia = false, loading = 'lazy', decoding = 'async', onError, ...resto
}: ImagenLivianaProps) {
  const [fallo, setFallo] = useState<{ src: string; etapa: number }>({ src: '', etapa: 0 })
  const etapas = etapasDe(src, anchos, quality, conTransparencia)
  const indice = Math.min(fallo.src === src ? fallo.etapa : 0, etapas.length - 1)
  const etapa = etapas[indice]

  return (
    <img
      {...resto}
      alt={alt}
      // sizes y srcSet antes que src: así el navegador no llega a pedir la versión de respaldo.
      sizes={etapa.srcSet ? sizes : undefined}
      srcSet={etapa.srcSet}
      src={etapa.src}
      loading={loading}
      decoding={decoding}
      onError={(e) => {
        if (indice < etapas.length - 1) setFallo({ src, etapa: indice + 1 })
        else onError?.(e)
      }}
    />
  )
}
