import { useTranslation } from 'react-i18next'
import { formatoMontoPlan, type MonedaPlan } from '@/config/planesPrecios'

type Props = {
  /** Días gratis calculados por el servidor (`diasPrueba`). */
  dias: number
  monto?: number | null
  moneda?: MonedaPlan
}

/** Texto traducido del beneficio: «2 meses gratis», «Primer mes gratis» o «N días gratis» (cifras del servidor). */
function useTextoBeneficio() {
  const { t } = useTranslation()
  return (dias: number): string => {
    if (dias > 0 && dias % 30 === 0) {
      const meses = dias / 30
      return meses === 1 ? t('emprende.beneficioMes') : t('emprende.beneficioMeses', { count: meses })
    }
    return t('emprende.beneficioDias', { count: dias })
  }
}

/** «2 meses gratis, luego ₡12.900/mes» + «Una vez por negocio.» (es/en/pt). Sin días > 0 no muestra nada. */
export default function BeneficioMesesGratis({ dias, monto, moneda }: Props) {
  const { t } = useTranslation()
  const texto = useTextoBeneficio()
  if (!Number.isInteger(dias) || dias <= 0) return null
  const beneficio = texto(dias)
  const montoTxt = monto != null && monto > 0 ? formatoMontoPlan(monto, moneda) : null
  const linea = montoTxt
    ? t('emprende.beneficioLuego', { beneficio, mensualidad: montoTxt })
    : t('emprende.beneficioLuegoPlan', { beneficio })
  return (
    <div data-testid="oferta-primer-mes" className="text-[13px] leading-5">
      <p className="font-semibold">{linea}</p>
      <p className="opacity-80">{t('emprende.beneficioUnaVez')}</p>
    </div>
  )
}
