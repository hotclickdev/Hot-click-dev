import { lazy, Suspense, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { urlGoogleMaps, urlMapaIncrustado } from '@/utils/mapaGoogle'
import { usePuede } from '@/utils/capacidades'
import { guardarPinBodega } from './bodegasVendedorApi'

const MapaBodega = lazy(() => import('./MapaBodega'))

type BodegaPin = {
  id: string
  nombre: string
  latitud?: number | null
  longitud?: number | null
}

/** Mapa de una bodega ya creada, y el formulario para marcar o cambiar el pin. */
export default function PinBodegaLista({ bodega }: { bodega: BodegaPin }) {
  const [lat, setLat] = useState<number | null>(bodega.latitud ?? null)
  const [lng, setLng] = useState<number | null>(bodega.longitud ?? null)
  const [abierto, setAbierto] = useState(false)
  const [guardado, setGuardado] = useState(true)
  const [error, setError] = useState('')
  const hayPin = lat != null && lng != null
  const puedeEditar = usePuede('editar')
  const { t } = useTranslation()

  async function guardar(latitud: number, longitud: number) {
    setLat(latitud)
    setLng(longitud)
    setError('')
    setGuardado(false)
    try {
      await guardarPinBodega(bodega.id, latitud, longitud)
      setGuardado(true)
    } catch (err: unknown) {
      console.error('[pin bodega]', err)
      setError(t('admin.vendedor.bodegas.errorPin'))
    }
  }

  if (!puedeEditar && !hayPin) return null

  return (
    <div className="mt-3 flex flex-col gap-2">
      {hayPin && !abierto ? <VistaPin nombre={bodega.nombre} latitud={lat} longitud={lng} /> : null}
      {puedeEditar ? (
        <button
          type="button"
          className="self-start text-sm font-semibold"
          style={{ color: 'var(--hc-link)' }}
          onClick={() => setAbierto((v) => !v)}
        >
          {hayPin ? t('admin.vendedor.bodegas.cambiarPin') : t('admin.vendedor.bodegas.marcarMapa')}
        </button>
      ) : null}
      {puedeEditar && abierto ? <Suspense fallback={null}><MapaBodega latitud={lat} longitud={lng} onCambio={guardar} guardado={guardado} /></Suspense> : null}
      {error ? <p className="text-sm text-hc-danger">{error}</p> : null}
    </div>
  )
}

function VistaPin({ nombre, latitud, longitud }: { nombre: string; latitud: number; longitud: number }) {
  const { t } = useTranslation()
  return (
    <>
      <iframe
        title={t('admin.vendedor.bodegas.mapaDe', { nombre })}
        src={urlMapaIncrustado(latitud, longitud)}
        className="h-36 w-full rounded-[14px] border border-hc-border"
        loading="lazy"
      />
      <a
        href={urlGoogleMaps(latitud, longitud)}
        target="_blank"
        rel="noopener noreferrer"
        className="text-sm font-semibold"
        style={{ color: 'var(--hc-link)' }}
      >
        {t('admin.vendedor.bodegas.abrirMapa')}
      </a>
    </>
  )
}
