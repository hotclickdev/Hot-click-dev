import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { RUTA_POLITICA_DEVOLUCION } from '@/legal/politicaDevolucion'

/** Carrito y checkout: hasta cuándo se puede cancelar, con enlace a la política completa. */
export default function AvisoDevolucion() {
  const { t } = useTranslation()
  return (
    <p className="text-[12px] leading-4 text-hc-n-600">
      {t('politicaDevolucion.avisoCompra')}{' '}
      <Link to={RUTA_POLITICA_DEVOLUCION} target="_blank" rel="noopener noreferrer" className="font-semibold text-hc-blue-600">
        {t('politicaDevolucion.verPolitica')}
      </Link>
    </p>
  )
}
