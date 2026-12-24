import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import useRecentlyViewedStore from '@/store/recentlyViewedStore'
import { formatPrice } from '@/utils/format'
import EncabezadoSeccion from './EncabezadoSeccion'
import { MAX_VISTOS } from '../homeCompraHelpers'
import ImagenLiviana from '@/components/ui/ImagenLiviana'

/** Vistos recientemente (Figma `7:170`): solo existe si hay historial. `enColumna`: el margen ya lo pone quien lo usa. */
export default function SeguiDondeLoDejaste({ enColumna = false }: Readonly<{ enColumna?: boolean }>) {
  const { t } = useTranslation()
  const vistos = useRecentlyViewedStore((s) => s.items).slice(0, MAX_VISTOS)
  if (vistos.length === 0) return null

  return (
    <section aria-labelledby="home-seguir" className={`flex flex-col gap-3 lg:gap-4 ${enColumna ? '' : 'px-4 pb-[6px] pt-[22px] lg:px-8 lg:pb-2 lg:pt-11 xl:px-[max(120px,calc((100%_-_1200px)/2))]'}`}>
      <EncabezadoSeccion id="home-seguir" titulo={t('home.compra.seguirTitulo')} nota={t('home.compra.seguirNota')} />
      <ul className="grid grid-cols-4 gap-[10px] lg:gap-4">
        {vistos.map((item) => (
          <li key={item.id}>
            <Link
              to={`/productos/${item.id}`}
              aria-label={t('home.viewProductAria', { name: item.nombre, price: formatPrice(item.precio) })}
              className="flex flex-col gap-[6px] lg:flex-row lg:items-center lg:gap-3 lg:rounded-[14px] lg:border lg:border-hc-n-200 lg:bg-hc-n-0 lg:py-2 lg:pl-2 lg:pr-4"
            >
              <span className="flex h-20 w-full items-center justify-center overflow-hidden rounded-[12px] bg-hc-blue-50 lg:size-16 lg:shrink-0 lg:rounded-[10px]">
                {item.imagenUrl
                  ? <ImagenLiviana src={item.imagenUrl} anchos={[160, 240, 320, 480]} sizes="(min-width: 1024px) 64px, 33vw" alt="" className="size-full object-cover" />
                  : <img src="/brand/hotclick-isotipo.png" alt="" className="h-3/5 object-contain" />}
              </span>
              <span className="flex min-w-0 flex-col gap-[2px]">
                <span className="hidden truncate text-[13px] font-medium leading-[normal] text-hc-n-900 lg:block">{item.nombre}</span>
                <span className="font-display text-[13px] font-semibold leading-[16px] text-hc-n-900 lg:text-[14px] lg:font-bold lg:leading-[18px]">{formatPrice(item.precio)}</span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
