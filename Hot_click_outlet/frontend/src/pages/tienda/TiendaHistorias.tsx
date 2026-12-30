import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import { detectVideo } from '@/pages/producto/productoHelpers'
import { Reproductor } from '@/pages/producto/ProductVideo'
import { tieneVideo, type ItemContenido } from './contenidoItems'
import { useContenidoTienda } from './contenidoTienda'

const MAX_HISTORIAS = 12
const ID_VISOR = 'historia-visor'

function Circulo({ item, activo, onElegir, registrarBoton }: { item: ItemContenido; activo: boolean; onElegir: () => void; registrarBoton: (boton: HTMLButtonElement | null) => void }) {
  const { t } = useTranslation()
  const titulo = item.titulo || t('tiendaEstilo.historiaSinTitulo')
  return (
    <button
      ref={registrarBoton}
      type="button"
      onClick={onElegir}
      aria-expanded={activo}
      aria-controls={activo ? ID_VISOR : undefined}
      aria-label={t('tiendaEstilo.historiaAbrir', { titulo })}
      className="flex w-[72px] shrink-0 flex-col items-center gap-1 text-center"
    >
      <span
        className={`flex size-[64px] items-center justify-center overflow-hidden rounded-full border-2 bg-[var(--t-surface)] ${
          activo ? 'border-[var(--t-accent)]' : 'border-[var(--t-border)]'
        }`}
      >
        {item.posterUrl
          ? <ImagenLiviana src={item.posterUrl} anchos={[80, 160]} sizes="64px" alt="" loading="lazy" decoding="async" className="size-full object-cover" />
          : <span aria-hidden="true" className="font-display text-[20px] font-extrabold text-hc-n-900">{titulo.slice(0, 1).toUpperCase()}</span>}
      </span>
      <span className="line-clamp-1 w-full text-[12px] leading-[14px] text-hc-n-600">{titulo}</span>
    </button>
  )
}

function Visor({ item }: { item: ItemContenido }) {
  const { t } = useTranslation()
  const titulo = item.titulo || t('tiendaEstilo.historiaSinTitulo')
  const embebido = detectVideo(item.videoUrl)
  if (embebido) return <Reproductor video={embebido} titulo={titulo} portada={item.posterUrl} />
  if (item.videoArchivoUrl) {
    return (
      <video
        controls
        preload="none"
        playsInline
        src={item.videoArchivoUrl}
        poster={item.posterUrl ?? undefined}
        aria-label={t('tiendaEstilo.historiaVideo', { titulo })}
        className="aspect-video w-full rounded-[14px] bg-hc-n-100 object-cover"
      />
    )
  }
  return item.posterUrl
    ? <ImagenLiviana src={item.posterUrl} anchos={[480, 640, 800]} sizes="(min-width: 560px) 560px, 100vw" alt={titulo} decoding="async" className="max-h-[420px] w-full rounded-[14px] object-cover" />
    : null
}

/**
 * «Historias» de la tienda: círculos arriba del perfil con el contenido que publicó el negocio y, al tocar uno,
 * su video o su foto en la misma página (sin ventanas). Sin contenido, o con el interruptor del servidor apagado
 * (404), no se dibuja.
 */
export default function TiendaHistorias({ slug }: { slug: string }) {
  const { t } = useTranslation()
  const items = useContenidoTienda(slug)
  const [elegida, setElegida] = useState<string | null>(null)
  const botones = useRef(new Map<string, HTMLButtonElement>())
  if (!items || items.length === 0) return null
  const historias = items.filter((i) => i.posterUrl || tieneVideo(i)).slice(0, MAX_HISTORIAS)
  if (historias.length === 0) return null
  const activa = historias.find((h) => h.id === elegida) ?? null
  const cerrar = () => {
    if (elegida) botones.current.get(elegida)?.focus()
    setElegida(null)
  }

  return (
    <section aria-labelledby="historias-tienda" className="hc-reveal mx-auto flex max-w-[1232px] flex-col gap-3 px-4 pb-2 pt-4 lg:pt-6">
      <h2 id="historias-tienda" className="sr-only">{t('tiendaEstilo.historiasTitulo')}</h2>
      <div className="-mx-4 flex gap-3 overflow-x-auto px-4 pb-1 scrollbar-none lg:mx-0 lg:px-0">
        {historias.map((h) => (
          <Circulo
            key={h.id}
            item={h}
            activo={h.id === elegida}
            onElegir={() => setElegida(h.id === elegida ? null : h.id)}
            registrarBoton={(boton) => { if (boton) botones.current.set(h.id, boton); else botones.current.delete(h.id) }}
          />
        ))}
      </div>
      {activa && (
        <div id={ID_VISOR} className="flex max-w-[560px] flex-col gap-2">
          <Visor item={activa} />
          <button
            type="button"
            onClick={cerrar}
            className="min-h-11 w-fit text-[13px] font-semibold text-hc-n-900 underline"
          >
            {t('tiendaEstilo.historiaCerrar')}
          </button>
        </div>
      )}
    </section>
  )
}
