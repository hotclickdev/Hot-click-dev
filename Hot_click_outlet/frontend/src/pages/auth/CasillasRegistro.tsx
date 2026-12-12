import { Link } from 'react-router-dom'
import type { TFunction } from 'i18next'

type CasillasRegistroProps = {
  t: TFunction
  aceptaTerminos: boolean
  onTerminos: (marcada: boolean) => void
  declaraMayoriaEdad: boolean
  onMayoriaEdad: (marcada: boolean) => void
}

const CLASE_FILA = 'flex cursor-pointer items-start gap-[10px] text-[12px] leading-[17px] text-hc-n-600'
const CLASE_CASILLA = 'mt-px size-4 shrink-0 accent-[var(--hc-blue-600)]'

/**
 * Casillas obligatorias del registro de comprador. H-92: cada casilla se nombra con su propio texto
 * (`aria-labelledby`); antes el árbol de accesibilidad las anunciaba como «on».
 */
export default function CasillasRegistro({ t, aceptaTerminos, onTerminos, declaraMayoriaEdad, onMayoriaEdad }: CasillasRegistroProps) {
  return (
    <>
      <label className={CLASE_FILA}>
        <input
          type="checkbox"
          required
          checked={aceptaTerminos}
          onChange={(e) => onTerminos(e.target.checked)}
          aria-labelledby="registro-terminos-texto"
          className={CLASE_CASILLA}
        />
        <span id="registro-terminos-texto">
          {t('register.terms')}{' '}
          <Link to="/terminos" target="_blank" rel="noopener noreferrer" className="font-semibold text-hc-blue-600">{t('register.termsLink')}</Link>
          {' '}{t('register.termsAnd')}{' '}
          <Link to="/privacidad" target="_blank" rel="noopener noreferrer" className="font-semibold text-hc-blue-600">{t('register.privacyLink')}</Link>.
        </span>
      </label>

      <label className={CLASE_FILA}>
        <input
          type="checkbox"
          required
          checked={declaraMayoriaEdad}
          onChange={(e) => onMayoriaEdad(e.target.checked)}
          aria-labelledby="registro-mayoria-texto"
          className={CLASE_CASILLA}
        />
        <span id="registro-mayoria-texto">{t('register.ageConfirm')}</span>
      </label>
    </>
  )
}
