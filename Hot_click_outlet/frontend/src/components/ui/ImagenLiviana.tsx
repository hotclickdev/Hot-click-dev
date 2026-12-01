import { useState, type ImgHTMLAttributes } from 'react'
import { getResponsiveImage } from '@/utils/imageUtils'

type ImagenLivianaProps = Omit<ImgHTMLAttributes<HTMLImageElement>, 'src' | 'srcSet' | 'sizes'> & {
  /** URL pública cruda (bucket OCI/S3) tal como viene del API. */
  src: string
  /** Anchos candidatos en px para el srcset (ver `ANCHOS_PROXY`). */
  anchos: readonly number[]
  /** Ancho mostrado, para que el navegador elija del srcset (p. ej. "(min-width: 768px) 25vw, 50vw"). */
  sizes: string
  quality?: number
}

/**
 * <img> para listados: pide al proxy /api/img la versión del ancho mostrado (srcset + sizes)
 * en vez del original de varios MB. Si el proxy falla (429, 503, objeto de otro bucket),
 * cae una sola vez a la URL original para no dejar la tarjeta sin foto.
 */
export default function ImagenLiviana({ src, anchos, sizes, alt = '', quality = 80, loading = 'lazy', decoding = 'async', onError, ...resto }: ImagenLivianaProps) {
  const [fallo, setFallo] = useState<string | null>(null)
  const original = fallo === src
  const optimizada = getResponsiveImage(src, anchos, quality)
  const usaProxy = !original && optimizada.src !== src

  return (
    <img
      {...resto}
      alt={alt}
      src={usaProxy ? optimizada.src : src}
      srcSet={usaProxy ? optimizada.srcSet : undefined}
      sizes={usaProxy ? sizes : undefined}
      loading={loading}
      decoding={decoding}
      onError={(e) => {
        if (usaProxy) setFallo(src)
        else onError?.(e)
      }}
    />
  )
}
