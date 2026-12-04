import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import ImagenLiviana from '@/components/ui/ImagenLiviana'
import type { ContenidoPublico } from '@/services/contenidoPublicoService'
import { portadaDeContenido } from '@/pages/contenido/contenidoHelpers'

/**
 * Tarjeta de un contenido de tienda. Todo el texto viene del vendedor y se pinta como texto plano.
 * `grande`: formato ancho para el bloque de la composición B. `llena`: ocupa el ancho de su celda (muro «Para vos»).
 */
const ETIQUETA = 'rounded-full bg-hc-n-0 px-2 py-[3px] text-[11px] font-semibold leading-[13px] text-hc-n-900'

export default function TarjetaContenido({ contenido, grande = false, llena = false }: { contenido: ContenidoPublico; grande?: boolean; llena?: boolean }) {
  const { t } = useTranslation()
  // Sin foto ni póster no se reserva el recuadro: la tarjeta queda solo con texto, sin espacios en blanco.
  const portada = portadaDeContenido(contenido)
  const tipo = t(`navegacionV2.contenido.tipos.${contenido.tipo}`)
  return (
    <Link
      to={`/contenido/${contenido.id}`}
      className={`flex overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-n-0 ${grande ? 'flex-col sm:flex-row' : llena ? 'h-full flex-col' : 'w-[220px] shrink-0 flex-col'}`}
    >
      {portada && (
        <span className={`relative block overflow-hidden bg-hc-n-100 ${grande ? 'aspect-video sm:aspect-auto sm:w-[280px] sm:shrink-0' : 'aspect-video'}`}>
          <ImagenLiviana src={portada} anchos={[240, 480, 640]} sizes={grande ? '(min-width: 640px) 280px, 100vw' : '220px'} alt="" className="size-full object-cover" loading="lazy" />
          <span className={`absolute left-2 top-2 ${ETIQUETA}`}>{tipo}</span>
        </span>
      )}
      <span className="flex min-w-0 flex-1 flex-col gap-1 p-3">
        {!portada && <span className={`w-fit border border-hc-n-200 ${ETIQUETA}`}>{tipo}</span>}
        <span className={`line-clamp-2 font-display font-bold leading-[normal] text-hc-n-900 ${grande ? 'text-[17px]' : 'text-[14px]'}`}>{contenido.titulo}</span>
        {grande && contenido.intro && <span className="line-clamp-2 text-[13px] leading-[18px] text-hc-n-600">{contenido.intro}</span>}
        <span className="truncate text-[12px] leading-[normal] text-hc-n-600">
          {t('navegacionV2.explorar.porTienda', { tienda: contenido.tienda.nombre })}
          {contenido.vistas > 0 && ` · ${t('navegacionV2.explorar.vistas', { count: contenido.vistas })}`}
        </span>
      </span>
    </Link>
  )
}
