import { lazy, Suspense, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { PuntoMapa } from '@/utils/mapaGoogle'
import EnlacesEntrega from './EnlacesEntrega'
import { MAX_TEXTO_PEGADO, puntoDesdeTexto, urlGoogleEntrega } from './ubicacionEntrega'

const MapaBodega = lazy(() => import('@/prototipo/compartido/MapaBodega'))

type Props = Readonly<{
  punto: PuntoMapa | null
  onPunto: (punto: PuntoMapa | null) => void
}>

const CLASE_BOTON =
  'inline-flex min-h-11 items-center justify-center rounded-xl border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text'

/**
 * Ubicación de entrega por mapa (pin), enlace de Google Maps/Waze o coordenadas. Con ubicación,
 * la dirección escrita pasa a ser «Referencias para llegar» y se genera el enlace de entrega.
 */
export default function UbicacionEntregaMapa({ punto, onPunto }: Props) {
  const { t } = useTranslation()
  const [mapaAbierto, setMapaAbierto] = useState(false)
  const [texto, setTexto] = useState('')
  const [error, setError] = useState(false)

  function aplicarTexto(valor: string) {
    setTexto(valor)
    if (!valor.trim()) { setError(false); return }
    const p = puntoDesdeTexto(valor)
    if (!p) { setError(true); return }
    setError(false)
    onPunto(p)
  }

  function quitar() {
    onPunto(null)
    setTexto('')
    setError(false)
    setMapaAbierto(false)
  }

  const enlace = punto ? urlGoogleEntrega(punto.latitud, punto.longitud) : null

  return (
    <fieldset className="flex flex-col gap-3 rounded-xl border border-hc-border p-3">
      <legend className="px-1 text-xs font-medium text-hc-muted">{t('admin.recoleccion.ubicacionTitulo')}</legend>
      <p className="text-xs text-hc-muted">{t('admin.recoleccion.ubicacionAyuda')}</p>
      <label className="block">
        <span className="mb-2 block text-xs font-medium text-hc-muted">{t('admin.recoleccion.pegarEnlace')}</span>
        <input
          type="text"
          value={texto}
          maxLength={MAX_TEXTO_PEGADO}
          onChange={(e) => aplicarTexto(e.target.value)}
          placeholder={t('admin.recoleccion.pegarEnlacePlaceholder')}
          autoComplete="off"
          aria-invalid={error}
          aria-describedby={error ? 'ubicacion-entrega-error' : undefined}
          className="min-h-11 w-full rounded-xl bg-hc-surface-2 px-3.5 text-sm text-hc-text"
        />
      </label>
      {error ? <p id="ubicacion-entrega-error" className="text-sm text-hc-danger" role="alert">{t('admin.recoleccion.enlaceInvalido')}</p> : null}
      <button type="button" className={CLASE_BOTON} onClick={() => setMapaAbierto((v) => !v)} aria-expanded={mapaAbierto}>
        {mapaAbierto ? t('admin.recoleccion.ocultarMapa') : t('admin.recoleccion.marcarEnMapa')}
      </button>
      {mapaAbierto ? (
        <Suspense fallback={<p className="text-sm text-hc-muted">{t('admin.recoleccion.cargandoMapa')}</p>}>
          <MapaBodega
            modo="entrega"
            latitud={punto?.latitud ?? null}
            longitud={punto?.longitud ?? null}
            onCambio={(latitud, longitud) => onPunto({ latitud, longitud })}
          />
        </Suspense>
      ) : null}
      {punto && enlace ? (
        <div className="flex flex-col gap-2" role="status" aria-live="polite">
          <p className="text-sm font-semibold text-hc-text">{t('admin.recoleccion.ubicacionLista')}</p>
          <p className="break-all text-xs text-hc-muted">{enlace}</p>
          <EnlacesEntrega punto={punto} />
          <button type="button" className="min-h-11 self-start text-sm font-semibold text-hc-danger" onClick={quitar}>
            {t('admin.recoleccion.quitarUbicacion')}
          </button>
        </div>
      ) : null}
    </fieldset>
  )
}
