import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { Campo } from './ui'
import {
  CENTRO_COSTA_RICA,
  ZOOM_PAIS,
  ZOOM_PUNTO,
  claveErrorGeolocalizacion,
  dentroDeCostaRica,
  puntoDesdeTexto,
  redondearCoordenada,
  type ClaveErrorUbicacion,
} from './mapaBodegaHelpers'

type Props = Readonly<{
  latitud: number | null
  longitud: number | null
  onCambio: (latitud: number, longitud: number) => void
}>

const CLASE_BOTON =
  'inline-flex min-h-12 items-center justify-center rounded-xl border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text disabled:opacity-60'

const ICONO_PIN = L.divIcon({
  className: '',
  html: '<span style="display:block;width:28px;height:28px;border-radius:50% 50% 50% 0;background:var(--hc-primary,#d62828);border:3px solid #fff;box-shadow:0 1px 6px rgba(0,0,0,.45);transform:rotate(-45deg)"></span>',
  iconSize: [28, 28],
  iconAnchor: [14, 28],
})

/**
 * Punto de recolección de la bodega sobre OpenStreetMap (Leaflet): clic en el mapa o pin arrastrable,
 * «Usar mi ubicación» y, como alternativa para teclado y lectores de pantalla, latitud y longitud escritas.
 * Atribución visible de OSM (política de uso de teselas).
 */
export default function MapaBodega({ latitud, longitud, onCambio }: Props) {
  const { t } = useTranslation()
  const contenedor = useRef<HTMLDivElement>(null)
  const mapa = useRef<L.Map | null>(null)
  const pin = useRef<L.Marker | null>(null)
  const onCambioRef = useRef(onCambio)
  const [errorGeo, setErrorGeo] = useState<ClaveErrorUbicacion | null>(null)
  const [errorManual, setErrorManual] = useState(false)
  const [buscando, setBuscando] = useState(false)
  const [textoLat, setTextoLat] = useState(latitud == null ? '' : String(latitud))
  const [textoLng, setTextoLng] = useState(longitud == null ? '' : String(longitud))
  const hayPin = latitud != null && longitud != null

  useEffect(() => { onCambioRef.current = onCambio }, [onCambio])

  const fijar = useCallback((lat: number, lng: number) => {
    const la = redondearCoordenada(lat)
    const lo = redondearCoordenada(lng)
    setTextoLat(String(la))
    setTextoLng(String(lo))
    setErrorManual(false)
    onCambioRef.current(la, lo)
  }, [])

  // Crea el mapa una sola vez.
  useEffect(() => {
    const el = contenedor.current
    if (!el || mapa.current) return
    const inicio: [number, number] = latitud != null && longitud != null ? [latitud, longitud] : [...CENTRO_COSTA_RICA]
    const m = L.map(el, { center: inicio, zoom: latitud != null ? ZOOM_PUNTO : ZOOM_PAIS, scrollWheelZoom: false })
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">OpenStreetMap</a> contributors',
    }).addTo(m)
    m.on('click', (e: L.LeafletMouseEvent) => fijar(e.latlng.lat, e.latlng.lng))
    mapa.current = m
    return () => {
      m.remove()
      mapa.current = null
      pin.current = null
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- el mapa se crea una vez; el pin se sincroniza abajo
  }, [fijar])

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
        fijar(p.lat, p.lng)
      })
      marcador.addTo(m)
      pin.current = marcador
    } else {
      pin.current.setLatLng([latitud, longitud])
    }
    m.setView([latitud, longitud], Math.max(m.getZoom(), ZOOM_PUNTO))
  }, [latitud, longitud, fijar, t])

  function usarAqui() {
    setErrorGeo(null)
    if (!window.isSecureContext) {
      setErrorGeo('geoInseguro')
      return
    }
    if (!navigator.geolocation) {
      setErrorGeo('geoNoSoportado')
      return
    }
    setBuscando(true)
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setBuscando(false)
        if (!dentroDeCostaRica(pos.coords.latitude, pos.coords.longitude)) {
          setErrorGeo('geoDesconocido')
          return
        }
        fijar(pos.coords.latitude, pos.coords.longitude)
      },
      (err) => {
        setBuscando(false)
        setErrorGeo(claveErrorGeolocalizacion(err.code))
      },
      { enableHighAccuracy: true, timeout: 15000, maximumAge: 60000 },
    )
  }

  function aplicarTexto(lat: string, lng: string) {
    if (!lat.trim() && !lng.trim()) return
    const punto = puntoDesdeTexto(lat, lng)
    if (!punto) {
      setErrorManual(true)
      return
    }
    fijar(punto.latitud, punto.longitud)
  }

  return (
    <section className="mt-4 flex flex-col gap-3" aria-labelledby="mapa-bodega-titulo">
      <h3 id="mapa-bodega-titulo" className="text-sm font-semibold text-hc-text">{t('admin.vendedor.bodega.mapaPuntoTitulo')}</h3>
      <p id="mapa-bodega-ayuda" className="text-xs text-hc-muted">{t('admin.vendedor.bodega.mapaAyuda')}</p>
      <div
        ref={contenedor}
        role="application"
        aria-label={t('admin.vendedor.bodega.mapaTitulo')}
        aria-describedby="mapa-bodega-ayuda"
        data-testid="mapa-bodega"
        className="z-0 h-64 w-full overflow-hidden rounded-[14px] border border-hc-border sm:h-80"
      />
      <p className="text-sm text-hc-muted" role="status" aria-live="polite">
        {buscando ? t('admin.vendedor.bodega.geoBuscando') : hayPin ? t('admin.vendedor.bodega.mapaPuntoFijado') : t('admin.vendedor.bodega.mapaSinPin')}
      </p>
      <button type="button" className={CLASE_BOTON} onClick={usarAqui} disabled={buscando}>
        {t('admin.vendedor.bodega.usarUbicacion')}
      </button>
      {errorGeo ? <p className="text-sm text-hc-danger" role="alert">{t(`admin.vendedor.bodega.${errorGeo}`)}</p> : null}
      <div className="grid grid-cols-2 gap-3">
        <div onBlur={() => aplicarTexto(textoLat, textoLng)}>
          <Campo etiqueta={t('admin.vendedor.bodega.latitud')} value={textoLat} onChange={setTextoLat} placeholder="9.9341" />
        </div>
        <div onBlur={() => aplicarTexto(textoLat, textoLng)}>
          <Campo etiqueta={t('admin.vendedor.bodega.longitud')} value={textoLng} onChange={setTextoLng} placeholder="-84.0795" />
        </div>
      </div>
      {errorManual ? <p className="text-sm text-hc-danger" role="alert">{t('admin.vendedor.bodega.coordenadaInvalida')}</p> : null}
    </section>
  )
}
