import { useEffect, useRef, useState } from 'react'
import {
  CENTRO_CR, ZOOM_CON_PIN, ZOOM_INICIAL_CR, ZOOM_MAX, ZOOM_MIN,
  aPixelMundo, dePixelMundo, posicionEnVisor, puntoEnVisor, redondearPunto, teselasVisibles, urlTesela,
  type Punto,
} from '@/utils/mapaTiles'

type Props = Readonly<{
  latitud: number | null
  longitud: number | null
  onCambio: (latitud: number, longitud: number) => void
}>

const ALTO = 224
/** Un gesto que se mueve más que esto es arrastre del mapa, no un clic para poner el pin. */
const UMBRAL_ARRASTRE = 5
const CLASE_ZOOM =
  'flex size-9 items-center justify-center rounded-lg border border-hc-border bg-hc-surface text-lg font-semibold text-hc-text shadow'

/**
 * Mapa de OpenStreetMap donde un clic pone el pin de la bodega. Arrastrar mueve el mapa; los botones + y −
 * acercan o alejan. Sin librería: las teselas son imágenes de tile.openstreetmap.org (permitido por la CSP).
 */
export default function MapaClicBodega({ latitud, longitud, onCambio }: Props) {
  const visor = useRef<HTMLDivElement>(null)
  const [ancho, setAncho] = useState(0)
  const pin: Punto | null = latitud != null && longitud != null ? { latitud, longitud } : null
  const [centro, setCentro] = useState<Punto>(pin ?? CENTRO_CR)
  const [zoom, setZoom] = useState(pin ? ZOOM_CON_PIN : ZOOM_INICIAL_CR)
  const gesto = useRef<{ x: number; y: number; centro: Punto; movido: boolean } | null>(null)

  useEffect(() => {
    const el = visor.current
    if (!el) return
    const medir = () => setAncho(el.clientWidth)
    medir()
    if (typeof ResizeObserver === 'undefined') return
    const obs = new ResizeObserver(medir)
    obs.observe(el)
    return () => obs.disconnect()
  }, [])

  // Si el pin cambia por otro camino (mi ubicación, enlace) y queda fuera de la vista, el mapa se centra ahí.
  // Se ajusta durante el render (patrón de React para estado derivado de props), sin efecto.
  const [pinVisto, setPinVisto] = useState<Punto | null>(pin)
  if (pin && (pinVisto?.latitud !== pin.latitud || pinVisto?.longitud !== pin.longitud)) {
    setPinVisto(pin)
    const visible = posicionEnVisor(centro, zoom, ancho || 1, ALTO, pin)
    const dentro = visible.x >= 0 && visible.x <= (ancho || 1) && visible.y >= 0 && visible.y <= ALTO
    if (!dentro) setCentro(pin)
  }

  function alPresionar(ev: React.PointerEvent<HTMLDivElement>) {
    if (ev.button !== 0) return
    ev.currentTarget.setPointerCapture(ev.pointerId)
    gesto.current = { x: ev.clientX, y: ev.clientY, centro, movido: false }
  }

  function alMover(ev: React.PointerEvent<HTMLDivElement>) {
    const g = gesto.current
    if (!g) return
    const dx = ev.clientX - g.x
    const dy = ev.clientY - g.y
    if (!g.movido && Math.hypot(dx, dy) < UMBRAL_ARRASTRE) return
    g.movido = true
    const c = aPixelMundo(g.centro, zoom)
    setCentro(dePixelMundo({ x: c.x - dx, y: c.y - dy }, zoom))
  }

  function alSoltar(ev: React.PointerEvent<HTMLDivElement>) {
    const g = gesto.current
    gesto.current = null
    if (!g || g.movido) return
    const caja = ev.currentTarget.getBoundingClientRect()
    const p = redondearPunto(puntoEnVisor(centro, zoom, caja.width, ALTO, ev.clientX - caja.left, ev.clientY - caja.top))
    onCambio(p.latitud, p.longitud)
  }

  function cambiarZoom(delta: number) {
    setZoom((z) => Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, z + delta)))
  }

  const teselas = ancho > 0 ? teselasVisibles(centro, zoom, ancho, ALTO) : []
  const marca = pin && ancho > 0 ? posicionEnVisor(centro, zoom, ancho, ALTO, pin) : null

  return (
    <div className="flex flex-col gap-1">
      <div
        ref={visor}
        role="application"
        aria-label="Mapa de la bodega. Hacé clic para poner el pin; arrastrá para mover el mapa."
        data-testid="mapa-clic-bodega"
        className="relative w-full cursor-crosshair touch-none select-none overflow-hidden rounded-[14px] border border-hc-border bg-hc-surface-2"
        style={{ height: ALTO }}
        onPointerDown={alPresionar}
        onPointerMove={alMover}
        onPointerUp={alSoltar}
        onPointerCancel={() => { gesto.current = null }}
      >
        {teselas.map((t) => (
          <img
            key={`${t.z}/${t.x}/${t.y}/${t.izquierda}`}
            src={urlTesela(t)}
            alt=""
            draggable={false}
            className="pointer-events-none absolute max-w-none"
            style={{ left: t.izquierda, top: t.arriba, width: 256, height: 256 }}
          />
        ))}
        {marca ? (
          <span
            aria-hidden="true"
            className="pointer-events-none absolute size-5 -translate-x-1/2 -translate-y-full"
            style={{ left: marca.x, top: marca.y }}
          >
            <svg viewBox="0 0 24 24" className="size-5 drop-shadow" fill="var(--hc-danger)">
              <path d="M12 2a7 7 0 0 0-7 7c0 5.2 7 13 7 13s7-7.8 7-13a7 7 0 0 0-7-7Zm0 9.5A2.5 2.5 0 1 1 12 6.5a2.5 2.5 0 0 1 0 5Z" />
            </svg>
          </span>
        ) : null}
        <div className="absolute right-2 top-2 flex flex-col gap-1" onPointerDown={(ev) => ev.stopPropagation()} onPointerUp={(ev) => ev.stopPropagation()}>
          <button type="button" className={CLASE_ZOOM} aria-label="Acercar el mapa" onClick={() => cambiarZoom(1)} disabled={zoom >= ZOOM_MAX}>+</button>
          <button type="button" className={CLASE_ZOOM} aria-label="Alejar el mapa" onClick={() => cambiarZoom(-1)} disabled={zoom <= ZOOM_MIN}>−</button>
        </div>
        <span className="pointer-events-none absolute bottom-0 right-0 bg-white/80 px-1.5 py-0.5 text-[10px] text-hc-muted">
          © colaboradores de OpenStreetMap
        </span>
      </div>
    </div>
  )
}
