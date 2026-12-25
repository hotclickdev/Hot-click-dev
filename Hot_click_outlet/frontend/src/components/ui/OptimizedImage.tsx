import { useState, type ImgHTMLAttributes, type SyntheticEvent } from 'react'
import ImagenLiviana from './ImagenLiviana'

export type OptimizedImageProps = {
  src?: string | null
  alt?: string
  /** Anchos candidatos y ancho mostrado: ver `ImagenLiviana`. */
  anchos: readonly number[]
  sizes: string
  className?: string
  /** Foto principal de la pantalla (LCP): se pide primero y se ve apenas llega, sin fundido. */
  priority?: boolean
  quality?: number
  onError?: ImgHTMLAttributes<HTMLImageElement>['onError']
}

/**
 * Foto con esqueleto mientras carga y aviso si no se pudo mostrar.
 * El contenedor debe tener `position: relative` y `overflow: hidden` para que el esqueleto lo cubra.
 */
export function OptimizedImage({
  src, alt, anchos, sizes, className = '', priority = false, quality = 80, onError: onErrorProp,
}: OptimizedImageProps) {
  // Por URL: al pasar de una foto a otra en la galería, una rota no deja el aviso puesto en las demás.
  const [cargada, setCargada] = useState<string | null>(null)
  const [rota, setRota] = useState<string | null>(null)

  if (!src || rota === src) {
    return (
      <div
        className={`absolute inset-0 flex items-center justify-center ${className}`}
        style={{ background: 'var(--hc-surface-2, #f1f5f9)', color: 'var(--hc-muted, #94a3b8)' }}
        role="img"
        aria-label={alt || 'Imagen no disponible'}
      >
        <svg width="40" height="40" viewBox="0 0 24 24" fill="none" aria-hidden="true">
          <rect x="3" y="5" width="18" height="14" rx="2" stroke="currentColor" strokeWidth="1.5" />
          <circle cx="8.5" cy="10" r="1.5" fill="currentColor" />
          <path d="M4 16l4.5-4.5L12 15l3-3 5 5" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
      </div>
    )
  }

  const lista = cargada !== null
  const fundido = priority ? '' : `transition-opacity duration-500 ease-in ${lista ? 'opacity-100' : 'opacity-0'}`
  return (
    <>
      {!lista && <div className="absolute inset-0 hc-skeleton" style={{ borderRadius: 0 }} aria-hidden="true" />}
      <ImagenLiviana
        src={src}
        anchos={anchos}
        sizes={sizes}
        quality={quality}
        alt={alt}
        // `relative`: queda por encima del esqueleto y se ve apenas llega.
        className={`relative ${fundido} ${className}`}
        loading={priority ? 'eager' : 'lazy'}
        fetchPriority={priority ? 'high' : 'auto'}
        decoding={priority ? 'sync' : 'async'}
        onLoad={() => setCargada(src)}
        onError={(e: SyntheticEvent<HTMLImageElement>) => { setRota(src); onErrorProp?.(e) }}
      />
    </>
  )
}

export default OptimizedImage
