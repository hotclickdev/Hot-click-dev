import { useRef } from 'react'
import { Link } from 'react-router-dom'
import { useIndicador } from '@/hooks/useIndicador'
import { useTranslation } from 'react-i18next'
import { encontrarV3Activa } from '@/config/featureFlags'
import { VISTAS_HOME, rutaDeVista, type VistaHome } from './navV2Helpers'

/**
 * Pestañas del inicio: Marcas, Productos y Explorar. Son enlaces: la pestaña activa queda en la URL y se puede compartir.
 * Como el prototipo «Mixto 4»: en el celular, un interruptor de tres partes; en PC, pestañas anchas con la activa
 * subrayada en rojo, pegadas al encabezado.
 */
export default function PestanasHome({ vista }: { vista: VistaHome }) {
  const { t } = useTranslation()
  const lista = useRef<HTMLUListElement>(null)
  useIndicador(lista)
  return (
    <nav aria-label={t('navegacionV2.pestanas.aria')} className="border-b border-hc-n-200 bg-hc-n-0 px-4 py-3 lg:px-8 lg:py-0 xl:px-[max(120px,calc((100%_-_1200px)/2))]">
      <ul ref={lista} className="relative flex rounded-[14px] bg-hc-n-100 p-1 lg:rounded-none lg:bg-transparent lg:p-0">
        <span aria-hidden="true" className="hc-indicador inset-y-1 rounded-[10px] bg-hc-n-0 shadow-[0px_1px_3px_0px_rgba(20,23,28,0.12)] lg:inset-y-auto lg:bottom-0 lg:h-0.5 lg:rounded-none lg:bg-hc-primary-boton lg:shadow-none" />
        {VISTAS_HOME.map((v) => {
          const activa = v === vista
          const movil = activa ? 'text-hc-n-900' : 'text-hc-n-600'
          const pc = activa ? 'lg:border-transparent lg:text-hc-n-900' : 'lg:border-transparent lg:text-hc-n-600 lg:hover:text-hc-n-900'
          return (
            <li key={v} data-activo={activa ? 'true' : 'false'} className="relative flex-1 lg:w-[160px] lg:flex-none">
              <Link
                to={rutaDeVista(v)}
                aria-current={activa ? 'page' : undefined}
                className={`flex min-h-11 items-center justify-center rounded-[10px] py-2 text-center text-[13px] font-semibold leading-[normal] lg:block lg:min-h-0 lg:rounded-none lg:border-b-2 lg:bg-transparent lg:py-[14px] lg:shadow-none ${movil} ${pc}`}
              >
                {encontrarV3Activa() && v === 'marcas' ? t('encontrarV3.pestanas.tiendas') : t(`navegacionV2.pestanas.${v}`)}
              </Link>
            </li>
          )
        })}
      </ul>
    </nav>
  )
}
