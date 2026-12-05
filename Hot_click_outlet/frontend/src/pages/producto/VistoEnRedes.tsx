import { useTranslation } from 'react-i18next'
import { urlSegura } from '@/pages/tienda/contenidoItems'
import { useContenidoTienda } from '@/pages/tienda/contenidoTienda'
import { videosVistoEnRedes } from './productoV2'
import { Reproductor } from './ProductVideo'

type Props = {
  /** `videoUrl` de la ficha. */
  videoUrl?: string | null
  /** Slug de la tienda: de ahí salen los videos del contenido. */
  slug?: string | null
  titulo: string
  tienda?: string | null
  portada?: string | null
}

/**
 * «Visto en redes»: el video de la ficha (`ProductVideo`) y los videos del contenido de la tienda
 * (`GET /api/tienda/{slug}/contenido`). Si no hay ninguno, o el contenido responde 404 por el interruptor
 * del servidor y la ficha no tiene video, la sección no se dibuja.
 */
export default function VistoEnRedes({ videoUrl, slug, titulo, tienda, portada }: Props) {
  const { t } = useTranslation()
  const items = useContenidoTienda(slug)
  const videos = videosVistoEnRedes(videoUrl, items, portada)
  if (videos.length === 0) return null

  return (
    <section aria-labelledby="visto-en-redes" className="flex flex-col gap-3 px-4 pb-4 pt-2 leading-[normal] lg:px-0 lg:pb-6 lg:pt-4">
      <div aria-hidden="true" className="h-px w-full bg-hc-n-200 lg:hidden" />
      <div className="flex flex-col gap-[2px]">
        <h2 id="visto-en-redes" className="font-display text-[17px] font-bold tracking-normal text-hc-n-900">
          {t('productoV2.redesTitulo')}
        </h2>
        <p className="text-[12px] text-hc-n-600">{tienda ? t('product.publicadoPor', { tienda }) : t('productoV2.redesAyuda')}</p>
      </div>
      <div className="grid gap-4 lg:grid-cols-2">
        {videos.map((v) => {
          const nombre = v.titulo || (v.origen === 'producto' ? t('productoV2.redesProducto') : t('productoV2.redesTienda'))
          return (
            <figure key={`${v.origen}-${v.clave}`} className="flex flex-col gap-2">
              {'archivo' in v ? (
                <video
                  controls
                  preload="none"
                  playsInline
                  poster={urlSegura(v.poster) ?? undefined}
                  src={v.archivo}
                  aria-label={t('productoV2.redesArchivo', { titulo: nombre })}
                  className="aspect-video w-full rounded-[14px] bg-hc-n-100 object-cover"
                />
              ) : (
                <Reproductor video={v.detectado} titulo={titulo || nombre} portada={v.poster} />
              )}
              <figcaption className="text-[13px] text-hc-n-600 wrap-anywhere">{nombre}</figcaption>
            </figure>
          )
        })}
      </div>
    </section>
  )
}
