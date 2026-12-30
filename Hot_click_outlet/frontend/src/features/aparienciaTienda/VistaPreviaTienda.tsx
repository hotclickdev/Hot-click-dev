import { useEffect, useId, useRef, useState, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import { useTranslation } from 'react-i18next'
import { fondoEnRevision, type AparienciaTienda } from '@/services/aparienciaTienda'
import TiendaHomeVista from '@/pages/tienda/TiendaHomeVista'
import { estiloMarcaTienda } from '@/pages/tienda/tiendaTheme'
import { fichaV2Activa } from '@/config/featureFlags'
import type { Producto } from '@/types/producto'
import type { EmpresaTiendaPublica } from '@/types/tienda'

type Dispositivo = 'celular' | 'computador'
type Modo = 'claro' | 'oscuro'

const ANCHO: Record<Dispositivo, number> = { celular: 390, computador: 1280 }
const DISPOSITIVOS: readonly Dispositivo[] = ['celular', 'computador']
const MODOS: readonly Modo[] = ['claro', 'oscuro']
/** Alto visible de la ventana de vista previa. */
const ALTO = 560
const NADA = () => undefined
const SIN_AGREGADOS = {}

type Props = {
  /** Borrador del fondo: lo elegido, guardado o no. */
  apariencia: AparienciaTienda
  /** Borrador del negocio: nombre, logo, colores y patrón (`estiloTienda`) elegidos, guardados o no. */
  empresa: EmpresaTiendaPublica
  productos: readonly Producto[]
}

/**
 * Vista previa en vivo de la tienda pública con el borrador. Es el mismo `TiendaHomeVista` que usa `/tienda/:slug`
 * (el único diseño de tienda), con los datos del negocio, ancho de celular o de computador y modo claro u oscuro.
 * No se puede tocar: es solo para mirar.
 */
export default function VistaPreviaTienda({ apariencia, empresa, productos }: Props) {
  const { t } = useTranslation()
  const idTitulo = useId()
  const [dispositivo, setDispositivo] = useState<Dispositivo>('celular')
  const [modo, setModo] = useState<Modo>(() => (typeof document !== 'undefined' && document.documentElement.classList.contains('dark') ? 'oscuro' : 'claro'))
  const caja = useRef<HTMLDivElement>(null)
  const [disponible, setDisponible] = useState(0)

  useEffect(() => {
    const nodo = caja.current
    if (!nodo || typeof ResizeObserver === 'undefined') return
    const medir = new ResizeObserver(([e]) => setDisponible(e.contentRect.width))
    medir.observe(nodo)
    return () => medir.disconnect()
  }, [])

  const ancho = ANCHO[dispositivo]
  const escala = disponible > 0 ? Math.min(1, disponible / ancho) : 1
  // Celular: ventana alta que se desplaza. Computador: proporción de pantalla, para no dejar un recuadro vacío debajo.
  const altoVisible = dispositivo === 'celular' ? ALTO : Math.round(ancho * escala * 0.62)

  return (
    <section aria-labelledby={idTitulo} className="rounded-[14px] border border-hc-border bg-hc-surface p-4">
      <h2 id={idTitulo} className="font-display text-[17px] font-bold text-hc-text">{t('aparienciaTienda.vista.titulo')}</h2>
      <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.vista.ayuda')}</p>
      <div className="mt-3 flex flex-wrap items-center gap-2">
        <Alternador<Dispositivo> etiqueta={t('aparienciaTienda.vista.dispositivo')} valor={dispositivo} opciones={DISPOSITIVOS} claveTexto="aparienciaTienda.vista.dispositivos" onCambiar={setDispositivo} />
        <Alternador<Modo> etiqueta={t('aparienciaTienda.vista.modo')} valor={modo} opciones={MODOS} claveTexto="aparienciaTienda.vista.modos" onCambiar={setModo} />
      </div>
      {fondoEnRevision(apariencia.fondoUrl) && <p role="status" className="mt-3 text-sm text-hc-text">{t('aparienciaTienda.vista.fondoEnRevision')}</p>}
      <div ref={caja} className="mt-3 flex justify-center">
        <div style={{ width: ancho * escala, height: altoVisible, maxWidth: '100%' }} className="overflow-hidden rounded-[12px] border border-hc-border" data-testid="vista-previa-tienda" data-vista-modo={modo}>
          <MarcoTienda
            ancho={ancho}
            alto={altoVisible / escala}
            escala={escala}
            oscuro={modo === 'oscuro'}
            titulo={t('aparienciaTienda.vista.region', { dispositivo: t(`aparienciaTienda.vista.dispositivos.${dispositivo}`) })}
          >
            <ContenidoVistaPrevia apariencia={apariencia} empresa={empresa} productos={productos} />
          </MarcoTienda>
        </div>
      </div>
    </section>
  )
}

/** Lo que se dibuja dentro del marco: la tienda real (`TiendaHomeVista`) con el borrador, sin interacción. */
export function ContenidoVistaPrevia({ apariencia, empresa, productos }: Props) {
  return (
    <div className="hc-tenant-theme" style={estiloMarcaTienda(empresa)}>
      <TiendaHomeVista
        slug="vista-previa"
        empresa={empresa}
        nombre={empresa.nombreComercial ?? ''}
        sobreNosotros={empresa.descripcion ?? ''}
        v2={fichaV2Activa()}
        coloresMarca
        apariencia={apariencia}
        productos={productos}
        categorias={[]}
        loading={false}
        loadError={false}
        catalogoNuevo={false}
        busquedaVacia={false}
        totalProductos={productos.length}
        page={0}
        totalPages={1}
        busqueda=""
        catActiva={null}
        agregados={SIN_AGREGADOS}
        onBusqueda={NADA}
        onBuscar={NADA}
        onFiltrar={NADA}
        onCargar={NADA}
        onAgregar={NADA}
        onLimpiar={NADA}
        onReintentar={NADA}
      />
    </div>
  )
}

/**
 * Marco de la vista previa: un iframe del mismo origen con las hojas de estilo de la aplicación y la tienda dibujada
 * dentro con un portal. Así la tienda responde al ancho del marco (390 o 1280 px) y no al de la pantalla, y el modo oscuro
 * (`html.dark` del iframe) es solo de la vista previa. Se escala para caber; dentro se desplaza como la tienda real.
 */
function MarcoTienda({ ancho, alto, escala, oscuro, titulo, children }: {
  ancho: number
  alto: number
  escala: number
  oscuro: boolean
  titulo: string
  children: ReactNode
}) {
  const marco = useRef<HTMLIFrameElement>(null)
  const [raiz, setRaiz] = useState<HTMLElement | null>(null)

  function alCargar() {
    const doc = marco.current?.contentDocument
    if (!doc) return
    doc.head.replaceChildren(...Array.from(document.head.querySelectorAll('link[rel="stylesheet"], style')).map((n) => doc.importNode(n, true)))
    doc.documentElement.lang = document.documentElement.lang
    doc.body.style.cssText = 'margin:0;background:var(--hc-bg)'
    const nodo = doc.createElement('div')
    nodo.inert = true
    doc.body.replaceChildren(nodo)
    setRaiz(nodo)
  }

  useEffect(() => {
    marco.current?.contentDocument?.documentElement.classList.toggle('dark', oscuro)
  }, [oscuro, raiz])

  return (
    <>
      <iframe
        ref={marco}
        title={titulo}
        sandbox="allow-same-origin"
        srcDoc="<!doctype html><html><head></head><body></body></html>"
        onLoad={alCargar}
        style={{ width: ancho, height: alto, border: 0, transform: `scale(${escala})`, transformOrigin: 'top left' }}
      />
      {raiz && createPortal(children, raiz)}
    </>
  )
}

function Alternador<T extends string>({ etiqueta, valor, opciones, claveTexto, onCambiar }: {
  etiqueta: string
  valor: T
  opciones: readonly T[]
  claveTexto: string
  onCambiar: (valor: T) => void
}) {
  const { t } = useTranslation()
  return (
    <div role="group" aria-label={etiqueta} className="flex rounded-[12px] bg-hc-surface-2 p-1">
      {opciones.map((o) => (
        <button
          key={o}
          type="button"
          aria-pressed={valor === o}
          onClick={() => onCambiar(o)}
          className={`min-h-11 rounded-[10px] px-4 text-sm font-semibold ${valor === o ? 'bg-hc-surface text-hc-accent' : 'text-hc-muted'}`}
        >
          {t(`${claveTexto}.${o}`)}
        </button>
      ))}
    </div>
  )
}
