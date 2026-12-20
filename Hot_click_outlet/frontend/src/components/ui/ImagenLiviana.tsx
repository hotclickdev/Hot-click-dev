import { useState, type ImgHTMLAttributes } from 'react'
import { ANCHO_MINIATURA, getResponsiveImage, srcSetUnsplash, urlMiniaturaBucket } from '@/utils/imageUtils'

type ImagenLivianaProps = Omit<ImgHTMLAttributes<HTMLImageElement>, 'src' | 'srcSet' | 'sizes'> & {
  /** URL pública cruda (bucket OCI/S3, Unsplash u otra) tal como viene del API. */
  src: string
  /** Anchos candidatos en px para el srcset (ver `ANCHOS_PROXY`). */
  anchos: readonly number[]
  /** Ancho mostrado, para que el navegador elija del srcset (p. ej. "(min-width: 768px) 25vw, 50vw"). */
  sizes: string
  quality?: number
}

/**
 * Etapas de la imagen, de más liviana a más segura; cada fallo pasa a la siguiente una sola vez:
 *  0. Miniatura WebP guardada junto a la foto (480 px) + variantes más grandes del proxy. Solo fotos subidas en WebP.
 *  1. Proxy /api/img con el ancho mostrado (fotos antiguas del bucket o miniatura inexistente).
 *  2. La URL original, para no dejar la tarjeta sin foto.
 * Unsplash va directo en WebP con srcset; cualquier otra URL se usa tal cual.
 */
export default function ImagenLiviana({ src, anchos, sizes, alt = '', quality = 80, loading = 'lazy', decoding = 'async', onError, ...resto }: ImagenLivianaProps) {
  const [fallo, setFallo] = useState<{ src: string; etapa: number }>({ src: '', etapa: 0 })
  const etapaActual = fallo.src === src ? fallo.etapa : 0

  const miniatura = urlMiniaturaBucket(src)
  const proxy = getResponsiveImage(src, anchos, quality)
  const usaProxy = proxy.src !== src
  const unsplash = !usaProxy && miniatura === null ? srcSetUnsplash(src, anchos) : undefined

  // Etapa efectiva: salta las que no aplican a esta URL.
  let etapa = etapaActual
  if (etapa === 0 && miniatura === null) etapa = usaProxy ? 1 : 2
  if (etapa === 1 && !usaProxy) etapa = 2

  let srcFinal = src
  let srcSet: string | undefined
  let sizesFinal: string | undefined
  if (etapa === 0 && miniatura) {
    // ≤ 480 px sale de la miniatura; los anchos mayores (pantallas densas) del proxy.
    const mayores = anchos.filter((a) => a > ANCHO_MINIATURA)
    const grandes = mayores.length > 0 ? getResponsiveImage(src, mayores, quality).srcSet : undefined
    srcFinal = miniatura
    srcSet = [`${miniatura} ${ANCHO_MINIATURA}w`, grandes].filter(Boolean).join(', ')
    sizesFinal = sizes
  } else if (etapa === 1) {
    srcFinal = proxy.src
    srcSet = proxy.srcSet
    sizesFinal = sizes
  } else if (unsplash) {
    srcFinal = src
    srcSet = unsplash
    sizesFinal = sizes
  }

  return (
    <img
      {...resto}
      alt={alt}
      src={srcFinal}
      srcSet={srcSet}
      sizes={sizesFinal}
      loading={loading}
      decoding={decoding}
      onError={(e) => {
        if (etapa < 2 && srcFinal !== src) setFallo({ src, etapa: etapa + 1 })
        else onError?.(e)
      }}
    />
  )
}
