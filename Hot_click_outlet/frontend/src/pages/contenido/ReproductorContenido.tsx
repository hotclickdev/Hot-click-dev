import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { detectVideo } from '@/pages/producto/productoHelpers'
import { medioDeContenido, portadaDeContenido } from './contenidoHelpers'
import type { ContenidoPublico } from '@/services/contenidoPublicoService'

/**
 * El medio del contenido: el archivo del vendedor con su póster, o el video insertado desde un enlace
 * (solo YouTube, Instagram o TikTok por https; el iframe recién se crea al tocar play). Sin video, la primera foto.
 */
export default function ReproductorContenido({ contenido }: { contenido: ContenidoPublico }) {
  const { t } = useTranslation()
  const [activo, setActivo] = useState(false)
  const medio = medioDeContenido(contenido)
  const portada = portadaDeContenido(contenido)
  const caja = 'relative w-full overflow-hidden rounded-[14px] bg-hc-n-100'

  if (medio.tipo === 'archivo') {
    return (
      <div className={`${caja} aspect-video`}>
        <video controls playsInline preload="metadata" poster={medio.poster ?? undefined} src={medio.src} aria-label={t('navegacionV2.contenido.videoDe', { titulo: contenido.titulo })} className="size-full bg-hc-n-900 object-contain" />
      </div>
    )
  }

  if (medio.tipo === 'enlace') {
    const video = detectVideo(medio.url)
    if (video?.embedUrl) {
      if (activo) {
        return (
          <div className={`${caja} ${video.vertical ? 'mx-auto aspect-[9/16] max-w-[340px]' : 'aspect-video'}`}>
            <iframe
              src={video.embedUrl}
              title={t('navegacionV2.contenido.videoDe', { titulo: contenido.titulo })}
              allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
              allowFullScreen
              loading="lazy"
              referrerPolicy="strict-origin-when-cross-origin"
              className="absolute inset-0 size-full border-0"
            />
          </div>
        )
      }
      return (
        <button type="button" onClick={() => setActivo(true)} aria-label={t('navegacionV2.contenido.reproducir', { titulo: contenido.titulo })} className={`${caja} block aspect-video`}>
          {(video.miniatura ?? portada) && <img src={video.miniatura ?? portada ?? undefined} alt="" loading="lazy" decoding="async" className="absolute inset-0 size-full object-cover" />}
          <span aria-hidden="true" className="absolute left-1/2 top-1/2 flex size-[60px] -translate-x-1/2 -translate-y-1/2 items-center justify-center rounded-full bg-hc-n-900/80">
            <svg viewBox="0 0 24 24" className="size-[30px] text-hc-n-0"><path d="M9 6.8v10.4c0 .6.7 1 1.2.6l8-5.2a.7.7 0 0 0 0-1.2l-8-5.2c-.5-.4-1.2 0-1.2.6z" fill="currentColor" /></svg>
          </span>
        </button>
      )
    }
    if (video) {
      return (
        <a href={video.url} target="_blank" rel="noopener noreferrer nofollow" className={`${caja} flex aspect-video items-center justify-center text-[14px] font-semibold text-hc-blue-600`}>
          {portada && <img src={portada} alt="" loading="lazy" decoding="async" className="absolute inset-0 size-full object-cover" />}
          <span className="relative rounded-full bg-hc-n-0 px-4 py-2">{t('navegacionV2.contenido.verVideo')}</span>
        </a>
      )
    }
  }

  if (!portada) return null
  return (
    <div className={`${caja} aspect-video`}>
      <img src={portada} alt={t('navegacionV2.contenido.imagen', { titulo: contenido.titulo })} loading="eager" decoding="async" className="size-full object-cover" />
    </div>
  )
}
