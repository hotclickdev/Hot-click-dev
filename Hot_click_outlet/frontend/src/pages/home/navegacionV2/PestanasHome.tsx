import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { VISTAS_HOME, rutaDeVista, type VistaHome } from './navV2Helpers'

/** Pestañas del inicio: Marcas, Productos y Explorar. Son enlaces: la pestaña activa queda en la URL y se puede compartir. */
export default function PestanasHome({ vista }: { vista: VistaHome }) {
  const { t } = useTranslation()
  return (
    <nav aria-label={t('navegacionV2.pestanas.aria')} className="border-b border-hc-n-200 bg-hc-n-0 px-4 lg:px-8 xl:px-[max(120px,calc((100%_-_1200px)/2))]">
      <ul className="flex gap-6">
        {VISTAS_HOME.map((v) => {
          const activa = v === vista
          return (
            <li key={v}>
              <Link
                to={rutaDeVista(v)}
                aria-current={activa ? 'page' : undefined}
                className={`block border-b-2 py-3 font-display text-[15px] font-bold leading-[normal] ${activa ? 'border-hc-n-900 text-hc-n-900' : 'border-transparent text-hc-n-600'}`}
              >
                {t(`navegacionV2.pestanas.${v}`)}
              </Link>
            </li>
          )
        })}
      </ul>
    </nav>
  )
}
