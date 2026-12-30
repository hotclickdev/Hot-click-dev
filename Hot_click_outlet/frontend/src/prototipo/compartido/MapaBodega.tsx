import { useCallback, useEffect, useId, useRef, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import {
  CENTRO_COSTA_RICA,
  ZOOM_PAIS,
  ZOOM_PUNTO,
  ZOOM_REGION,
  consultaBuscador,
  obtenerUbicacionActual,
  redondearCoordenada,
  type ClaveErrorUbicacion,
} from './mapaBodegaHelpers'
import {
  ESPERA_NOMINATIM_MS,
  MAX_TEXTO_PEGADO,
  buscarLugar,
  esperarTurnoNominatim,
  puntoDesdeTexto,
  urlBuscarEnGoogleMaps,
  type ClaveErrorEntrada,
  type ResultadoBusqueda,
} from './mapaEntradaHelpers'

/** Cómo se fijó el punto: con el GPS, en el mapa (toque o arrastre), o con el buscador o un enlace. */
export type OrigenPunto = 'ubicacion' | 'mapa' | 'texto'

type Props = Readonly<{
  latitud: number | null
  longitud: number | null
  onCambio: (latitud: number, longitud: number, origen: OrigenPunto) => void
  /** `true` solo cuando el punto ya quedó guardado en el servidor; si no, se muestra «falta guardar». */
  guardado?: boolean
  /** `bodega` (por defecto): buscador de dirección y «falta guardar». `entrega`: sin buscador (datos del cliente final) ni aviso de guardado. `alta`: como `bodega`, con «Usar mi ubicación» y el buscador a la vista, y las otras formas plegadas. */
  modo?: 'bodega' | 'entrega' | 'alta'
  /** Centro solicitado al elegir provincia, cantón o distrito: mueve el mapa sin mover el pin. */
  centro?: readonly [number, number] | null
  /** Zona ya elegida que prellena el buscador mientras el usuario no escriba otro texto. */
  sugerenciaBusqueda?: string
}>

const CLASE_INPUT =
  'min-h-12 w-full rounded-xl border border-hc-border bg-hc-surface px-3 text-sm text-hc-text'

const CLASE_BOTON =
  'inline-flex min-h-12 items-center justify-center rounded-xl border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text disabled:opacity-60'

const CLASE_BOTON_PRINCIPAL =
  'inline-flex min-h-12 items-center justify-center rounded-xl bg-hc-primary-boton px-4 text-sm font-bold text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:opacity-60'

const ICONO_PIN = L.divIcon({
  className: '',
  html: '<span style="display:block;width:28px;height:28px;border-radius:50% 50% 50% 0;background:var(--hc-primary,#d62828);border:3px solid #fff;box-shadow:0 1px 6px rgba(0,0,0,.45);transform:rotate(-45deg)"></span>',
  iconSize: [28, 28],
  iconAnchor: [14, 28],
})

/**
 * Punto de recolección de la bodega sobre OpenStreetMap (Leaflet): clic en el mapa o pin arrastrable,
 * y «Usar mi ubicación». Las coordenadas nunca se muestran como números editables: el negocio solo ve
 * «Ubicación guardada». Atribución visible de OSM (política de uso de teselas).
 */
export default function MapaBodega({ latitud, longitud, onCambio, guardado = false, modo = 'bodega', centro = null, sugerenciaBusqueda }: Props) {
  const conBuscador = modo !== 'entrega'
  const esAlta = modo === 'alta'
  const { t } = useTranslation()
  const contenedor = useRef<HTMLDivElement>(null)
  const mapa = useRef<L.Map | null>(null)
  const pin = useRef<L.Marker | null>(null)
  const onCambioRef = useRef(onCambio)
  const [errorGeo, setErrorGeo] = useState<ClaveErrorUbicacion | null>(null)
  const [buscando, setBuscando] = useState(false)
  const [teselasFallan, setTeselasFallan] = useState(false)
  const [textoPegado, setTextoPegado] = useState('')
  const [errorEntrada, setErrorEntrada] = useState<ClaveErrorEntrada | null>(null)
  const [consulta, setConsulta] = useState('')
  const [consultaEditada, setConsultaEditada] = useState(false)
  const consultaVisible = conBuscador ? consultaBuscador(consulta, consultaEditada, sugerenciaBusqueda) : consulta
  const [buscandoLugar, setBuscandoLugar] = useState(false)
  const [resultados, setResultados] = useState<ResultadoBusqueda[]>([])
  const [errorBusqueda, setErrorBusqueda] = useState<ClaveErrorEntrada | null>(null)
  const idBase = useId()
  const idPegar = `${idBase}-pegar`
  const idBuscar = `${idBase}-buscar`
  const abortar = useRef<AbortController | null>(null)
  /** Sube con cada punto fijado: una respuesta tardía del GPS no pisa lo que el usuario marcó mientras tanto. */
  const cambios = useRef(0)
  const temporizador = useRef<number | undefined>(undefined)
  const [enfriando, setEnfriando] = useState(false)
  const hayPin = latitud != null && longitud != null

  useEffect(() => { onCambioRef.current = onCambio }, [onCambio])

  const fijar = useCallback((lat: number, lng: number, origen: OrigenPunto) => {
    const la = redondearCoordenada(lat)
    const lo = redondearCoordenada(lng)
    cambios.current += 1
    setErrorGeo(null)
    onCambioRef.current(la, lo, origen)
  }, [])

  // Crea el mapa una sola vez.
  useEffect(() => {
    const el = contenedor.current
    if (!el || mapa.current) return
    const inicio: [number, number] = latitud != null && longitud != null
      ? [latitud, longitud]
      : centro
        ? [centro[0], centro[1]]
        : [...CENTRO_COSTA_RICA]
    const zoomInicial = latitud != null ? ZOOM_PUNTO : centro ? ZOOM_REGION : ZOOM_PAIS
    const m = L.map(el, { center: inicio, zoom: zoomInicial, scrollWheelZoom: false })
    let cargadas = 0
    let falladas = 0
    const teselas = L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      // OSM exige un Referer válido: se fuerza aunque la página pida otra política.
      referrerPolicy: 'strict-origin-when-cross-origin',
      attribution: '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">OpenStreetMap</a> contributors',
    })
    teselas.on('tileload', () => { cargadas += 1; setTeselasFallan(false) })
    teselas.on('tileerror', () => {
      falladas += 1
      if (cargadas === 0 && falladas >= 3) setTeselasFallan(true)
    })
    teselas.addTo(m)
    // El contenedor puede medir 0 al montarse (paso animado, panel que se abre): se recalcula al cambiar de tamaño.
    const observador = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(() => m.invalidateSize())
    observador?.observe(el)
    const t0 = window.setTimeout(() => m.invalidateSize(), 350)
    m.on('click', (e: L.LeafletMouseEvent) => fijar(e.latlng.lat, e.latlng.lng, 'mapa'))
    mapa.current = m
    return () => {
      window.clearTimeout(t0)
      observador?.disconnect()
      m.remove()
      mapa.current = null
      pin.current = null
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- el mapa se crea una vez; el pin se sincroniza abajo
  }, [fijar])

  // Al elegir provincia, cantón o distrito, centra el mapa en esa zona (sin tocar el pin).
  useEffect(() => {
    const m = mapa.current
    if (!m || !centro) return
    // Sin animación: Leaflet descarta un `setView` que llega durante otro zoom animado (el del pin se perdería).
    m.setView([centro[0], centro[1]], ZOOM_REGION, { animate: false })
  }, [centro])

  // Sincroniza el pin con las coordenadas del formulario.
  useEffect(() => {
    const m = mapa.current
    if (!m) return
    if (latitud == null || longitud == null) {
      pin.current?.remove()
      pin.current = null
      return
    }
    if (!pin.current) {
      const marcador = L.marker([latitud, longitud], { icon: ICONO_PIN, draggable: true, keyboard: false, alt: t('admin.vendedor.bodega.mapaPinAlt') })
      marcador.on('dragend', () => {
        const p = marcador.getLatLng()
        fijar(p.lat, p.lng, 'mapa')
      })
      marcador.addTo(m)
      pin.current = marcador
    } else {
      pin.current.setLatLng([latitud, longitud])
    }
    m.setView([latitud, longitud], Math.max(m.getZoom(), ZOOM_PUNTO))
  }, [latitud, longitud, fijar, t])

  useEffect(() => () => { abortar.current?.abort(); window.clearTimeout(temporizador.current) }, [])

  function fijarDesdeTexto() {
    const r = puntoDesdeTexto(textoPegado)
    if ('error' in r) {
      setErrorEntrada(r.error)
      return
    }
    setErrorEntrada(null)
    setTextoPegado('')
    fijar(r.punto.latitud, r.punto.longitud, 'texto')
  }

  async function buscarDireccion() {
    if (enfriando) return
    setEnfriando(true)
    window.clearTimeout(temporizador.current)
    temporizador.current = window.setTimeout(() => setEnfriando(false), ESPERA_NOMINATIM_MS)
    abortar.current?.abort()
    const ctl = new AbortController()
    abortar.current = ctl
    setErrorBusqueda(null)
    setResultados([])
    setBuscandoLugar(true)
    await esperarTurnoNominatim()
    if (ctl.signal.aborted) return
    const r = await buscarLugar(consultaVisible, undefined, ctl.signal)
    if (ctl.signal.aborted) return
    setBuscandoLugar(false)
    if ('error' in r) setErrorBusqueda(r.error)
    else setResultados(r.resultados)
  }

  async function usarAqui() {
    setErrorGeo(null)
    setBuscando(true)
    const cambiosAlPedir = cambios.current
    const r = await obtenerUbicacionActual()
    setBuscando(false)
    if (cambios.current !== cambiosAlPedir) return
    if ('error' in r) {
      setErrorGeo(r.error)
      return
    }
    fijar(r.punto.latitud, r.punto.longitud, 'ubicacion')
  }

  const botonUbicacion = (
    <>
      <button type="button" className={esAlta ? CLASE_BOTON_PRINCIPAL : CLASE_BOTON} onClick={() => { void usarAqui() }} disabled={buscando}>
        {t('admin.vendedor.bodega.usarUbicacion')}
      </button>
      {errorGeo ? <p className="text-sm text-hc-danger" role="alert">{t(`admin.vendedor.bodega.${errorGeo}`)}</p> : null}
    </>
  )

  const buscador = conBuscador ? (<>
    {esAlta ? null : <h4 className="text-sm font-semibold text-hc-text">{t('admin.vendedor.bodega.buscarTitulo')}</h4>}
    <form
      className="flex flex-col gap-2 sm:flex-row sm:items-end"
      onSubmit={(e) => { e.preventDefault(); void buscarDireccion() }}
    >
      <div className="flex-1">
        <label htmlFor={idBuscar} className="mb-1 block text-xs font-medium text-hc-muted">{t('admin.vendedor.bodega.buscarEtiqueta')}</label>
        <input
          id={idBuscar}
          type="search"
          className={CLASE_INPUT}
          value={consultaVisible}
          maxLength={160}
          autoComplete="off"
          placeholder={t('admin.vendedor.bodega.buscarPlaceholder')}
          onChange={(e) => { setConsulta(e.target.value); setConsultaEditada(true) }}
        />
      </div>
      <button type="submit" className={CLASE_BOTON} disabled={buscandoLugar || enfriando}>
        {buscandoLugar ? t('admin.vendedor.bodega.buscandoLugar') : t('admin.vendedor.bodega.buscarBoton')}
      </button>
    </form>
    {errorBusqueda ? <p className="text-sm text-hc-danger" role="alert">{t(`admin.vendedor.bodega.${errorBusqueda}`)}</p> : null}
    {resultados.length ? (
      <ul className="flex flex-col gap-1" aria-label={t('admin.vendedor.bodega.buscarResultados')}>
        {resultados.map((r) => (
          <li key={`${r.latitud},${r.longitud},${r.nombre}`}>
            <button
              type="button"
              className="min-h-12 w-full rounded-xl border border-hc-border bg-hc-surface px-3 py-2 text-left text-sm text-hc-text"
              onClick={() => { setResultados([]); fijar(r.latitud, r.longitud, 'texto') }}
            >
              {r.nombre}
            </button>
          </li>
        ))}
      </ul>
    ) : null}
    <p className="text-xs text-hc-muted">{t('admin.vendedor.bodega.buscarAtribucion')}</p>
  </>) : null

  return (
    <section className="mt-4 flex flex-col gap-3" aria-labelledby="mapa-bodega-titulo">
      <h3 id="mapa-bodega-titulo" className="text-sm font-semibold text-hc-text">{t('admin.vendedor.bodega.mapaPuntoTitulo')}</h3>
      <p id="mapa-bodega-ayuda" className="text-xs text-hc-muted">{t('admin.vendedor.bodega.mapaAyuda')}</p>
      {esAlta ? botonUbicacion : null}
      <div
        ref={contenedor}
        role="application"
        aria-label={t('admin.vendedor.bodega.mapaTitulo')}
        aria-describedby="mapa-bodega-ayuda"
        data-testid="mapa-bodega"
        className="z-0 h-64 min-h-64 w-full min-w-0 overflow-hidden rounded-[14px] border border-hc-border sm:h-80"
      />
      <p className="text-sm text-hc-muted" role="status" aria-live="polite">
        {buscando
          ? t('admin.vendedor.bodega.geoBuscando')
          : hayPin
            ? t(guardado || !conBuscador ? 'admin.vendedor.bodega.mapaPuntoFijado' : 'admin.vendedor.bodega.mapaPuntoPendiente')
            : t('admin.vendedor.bodega.mapaSinPin')}
      </p>
      {teselasFallan ? <p className="text-sm text-hc-danger" role="alert">{t('admin.vendedor.bodega.mapaTeselasError')}</p> : null}
      {esAlta ? null : botonUbicacion}
      {esAlta ? <div className="flex flex-col gap-2">{buscador}</div> : null}

      <OtrasFormas plegadas={esAlta}>
        {esAlta ? null : buscador}

        <a
          href={urlBuscarEnGoogleMaps(consultaVisible)}
          target="_blank"
          rel="noopener noreferrer"
          className={CLASE_BOTON}
        >
          {t('admin.vendedor.bodega.googleBuscar')}
          <span className="sr-only"> {t('admin.vendedor.bodega.googleNuevaPestana')}</span>
        </a>
        <form className="flex flex-col gap-2 sm:flex-row sm:items-end" onSubmit={(e) => { e.preventDefault(); fijarDesdeTexto() }}>
          <div className="flex-1">
            <label htmlFor={idPegar} className="mb-1 block text-xs font-medium text-hc-muted">{t('admin.vendedor.bodega.pegarEtiqueta')}</label>
            <input
              id={idPegar}
              type="text"
              className={CLASE_INPUT}
              value={textoPegado}
              maxLength={MAX_TEXTO_PEGADO}
              autoComplete="off"
              inputMode="url"
              aria-describedby={`${idPegar}-ayuda`}
              placeholder={t('admin.vendedor.bodega.pegarPlaceholder')}
              onChange={(e) => { setTextoPegado(e.target.value); setErrorEntrada(null) }}
            />
          </div>
          <button type="submit" className={CLASE_BOTON}>{t('admin.vendedor.bodega.pegarBoton')}</button>
        </form>
        <p id={`${idPegar}-ayuda`} className="text-xs text-hc-muted">{t('admin.vendedor.bodega.pegarAyuda')}</p>
        {errorEntrada ? <p className="text-sm text-hc-danger" role="alert">{t(`admin.vendedor.bodega.${errorEntrada}`)}</p> : null}
      </OtrasFormas>
    </section>
  )
}

/** Buscador y pegado de enlace: a la vista, o plegados para que el alta quede corta. */
function OtrasFormas({ plegadas, children }: Readonly<{ plegadas: boolean; children: ReactNode }>) {
  const { t } = useTranslation()
  if (!plegadas) return <div className="flex flex-col gap-2 border-t border-hc-border pt-3">{children}</div>
  return (
    <details className="rounded-xl border border-hc-border bg-hc-surface px-4">
      <summary className="min-h-12 cursor-pointer py-3.5 text-sm font-semibold text-hc-text">
        {t('admin.vendedor.bodega.buscarTitulo')}
      </summary>
      <div className="flex flex-col gap-2 pb-4">{children}</div>
    </details>
  )
}
