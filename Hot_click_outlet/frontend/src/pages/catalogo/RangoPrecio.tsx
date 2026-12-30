import { useTranslation } from 'react-i18next'

import { formatPrice } from '../../utils/format'
import { PASO_RANGO } from './rangoPrecioHelpers'
import { minimoVaArriba, posicionesRango, valorArrastreMaximo, valorArrastreMinimo } from './rangoPrecioTiradores'

// El tirador se dibuja con un degradado radial (círculo de 20 px: centro blanco y anillo azul de 2 px)
// sobre una caja de 44 px de alto: la zona que se puede tocar mide 44 px sin cambiar el dibujo.
const CLASE_TIRADOR =
  'hc-input-libre pointer-events-none absolute inset-0 h-5 w-full appearance-none bg-transparent '
  + 'focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-focus-ring '
  + '[&::-webkit-slider-thumb]:pointer-events-auto [&::-webkit-slider-thumb]:h-11 [&::-webkit-slider-thumb]:w-5 [&::-webkit-slider-thumb]:cursor-pointer '
  + '[&::-webkit-slider-thumb]:appearance-none [&::-webkit-slider-thumb]:rounded-full '
  + '[&::-webkit-slider-thumb]:bg-[radial-gradient(circle_closest-side,var(--hc-n-0)_0_8px,var(--hc-blue-600)_8px_10px,transparent_10px)] '
  + '[&::-moz-range-thumb]:pointer-events-auto [&::-moz-range-thumb]:h-11 [&::-moz-range-thumb]:w-5 [&::-moz-range-thumb]:cursor-pointer '
  + '[&::-moz-range-thumb]:rounded-full [&::-moz-range-thumb]:border-0 '
  + '[&::-moz-range-thumb]:bg-[radial-gradient(circle_closest-side,var(--hc-n-0)_0_8px,var(--hc-blue-600)_8px_10px,transparent_10px)]'

/**
 * Rango visual de la hoja de filtros (Figma `26:902`): pista de 4 px y dos tiradores de 20 px.
 * Edita los mismos campos de precio mínimo y máximo: un máximo igual al tope equivale a "sin máximo".
 */
export default function RangoPrecio({
  tope, priceMin, priceMax, setPriceMin, setPriceMax,
}: {
  tope: number
  priceMin: string
  priceMax: string
  setPriceMin: (v: string) => void
  setPriceMax: (v: string) => void
}) {
  const { t } = useTranslation()
  if (tope <= 0) return null
  const { minimo, maximo, izquierda, ancho } = posicionesRango(priceMin, priceMax, tope)
  const minArriba = minimoVaArriba(minimo, maximo, tope)

  return (
    <div className="relative h-5 w-full">
      <div className="absolute left-0 top-2 h-1 w-full rounded-[2px] bg-hc-n-200" />
      <div className="absolute top-2 h-1 rounded-[2px] bg-hc-blue-600" style={{ left: `${izquierda}%`, width: `${ancho}%` }} />
      <input
        type="range"
        min={0}
        max={tope}
        step={PASO_RANGO}
        value={minimo}
        aria-label={t('products.priceMin')}
        aria-valuetext={formatPrice(minimo)}
        onChange={(e) => {
          const valor = valorArrastreMinimo(Number(e.target.value), minimo, maximo)
          setPriceMin(valor <= 0 ? '' : String(valor))
        }}
        className={minArriba ? `${CLASE_TIRADOR} z-10` : CLASE_TIRADOR}
      />
      <input
        type="range"
        min={0}
        max={tope}
        step={PASO_RANGO}
        value={maximo}
        aria-label={t('products.priceMax')}
        aria-valuetext={formatPrice(maximo)}
        onChange={(e) => {
          const valor = valorArrastreMaximo(Number(e.target.value), minimo, maximo)
          setPriceMax(valor >= tope ? '' : String(valor))
        }}
        className={CLASE_TIRADOR}
      />
    </div>
  )
}
