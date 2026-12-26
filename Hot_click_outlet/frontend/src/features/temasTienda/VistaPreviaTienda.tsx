import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { fondoEnRevision, type AparienciaTienda } from '@/services/aparienciaTienda'
import type { Producto } from '@/types/producto'
import type { EmpresaTiendaPublica } from '@/types/tienda'
import PerfilConTema from './PerfilConTema'
import { temaPorId } from './temas'

type Dispositivo = 'celular' | 'computador'
type Modo = 'claro' | 'oscuro'

const ANCHO: Record<Dispositivo, number> = { celular: 390, computador: 1280 }
const DISPOSITIVOS: readonly Dispositivo[] = ['celular', 'computador']
const MODOS: readonly Modo[] = ['claro', 'oscuro']
/** Alto visible de la ventana de vista previa; dentro se desplaza como la tienda real. */
const ALTO = 560
const NADA = () => undefined
const SIN_AGREGADOS = {}

type Props = {
  /** Borrador: lo elegido, guardado o no. */
  apariencia: AparienciaTienda
  empresa: EmpresaTiendaPublica
  nombre: string
  productos: readonly Producto[]
}

/**
 * Vista previa en vivo de la tienda pública con el borrador. Es el mismo `PerfilConTema` que usa `/tienda/:slug`,
 * con los datos del negocio, ancho de celular o de computador y modo claro u oscuro. No se puede tocar: es solo para mirar.
 */
export default function VistaPreviaTienda({ apariencia, empresa, nombre, productos }: Props) {
  const { t } = useTranslation()
  const idTitulo = useId()
  const [dispositivo, setDispositivo] = useState<Dispositivo>('celular')
  const [modo, setModo] = useState<Modo>(() => (typeof document !== 'undefined' && document.documentElement.classList.contains('dark') ? 'oscuro' : 'claro'))
  const caja = useRef<HTMLDivElement>(null)
  const [disponible, setDisponible] = useState(0)
  const tema = temaPorId(apariencia.temaId)

  useEffect(() => {
    const nodo = caja.current
    if (!nodo || typeof ResizeObserver === 'undefined') return
    const medir = new ResizeObserver(([e]) => setDisponible(e.contentRect.width))
    medir.observe(nodo)
    return () => medir.disconnect()
  }, [])

  const ancho = ANCHO[dispositivo]
  const escala = disponible > 0 ? Math.min(1, disponible / ancho) : 1

  return (
    <section aria-labelledby={idTitulo} className="rounded-[14px] border border-hc-border bg-hc-surface p-4">
      <h2 id={idTitulo} className="font-display text-[17px] font-bold text-hc-text">{t('aparienciaTienda.vista.titulo')}</h2>
      <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.vista.ayuda')}</p>
      <div className="mt-3 flex flex-wrap items-center gap-2">
        <Alternador<Dispositivo> etiqueta={t('aparienciaTienda.vista.dispositivo')} valor={dispositivo} opciones={DISPOSITIVOS} claveTexto="aparienciaTienda.vista.dispositivos" onCambiar={setDispositivo} />
        <Alternador<Modo> etiqueta={t('aparienciaTienda.vista.modo')} valor={modo} opciones={MODOS} claveTexto="aparienciaTienda.vista.modos" onCambiar={setModo} />
      </div>
      {tema && fondoEnRevision(apariencia.fondoUrl) && <p role="status" className="mt-3 text-sm text-hc-text">{t('aparienciaTienda.vista.fondoEnRevision')}</p>}
      <div ref={caja} className="mt-3 flex justify-center">
        {tema ? (
          <div
            role="region"
            tabIndex={0}
            aria-label={t('aparienciaTienda.vista.region', { dispositivo: t(`aparienciaTienda.vista.dispositivos.${dispositivo}`) })}
            className="overflow-y-auto overflow-x-hidden rounded-[12px] border border-hc-border"
            style={{ width: ancho * escala, maxHeight: ALTO, maxWidth: '100%' }}
            data-testid="vista-previa-tienda"
            data-vista-tt={modo}
          >
            <div inert style={{ width: ancho, zoom: escala, ['--tt-alto-fondo' as string]: `${ALTO / escala}px` }}>
              <PerfilConTema
                tema={tema}
                apariencia={apariencia}
                empresa={empresa}
                slug="vista-previa"
                nombre={nombre}
                sobreNosotros={empresa.descripcion ?? ''}
                tituloCatalogo={t('tienda.productos')}
                productos={productos}
                agregados={SIN_AGREGADOS}
                onAgregar={NADA}
              />
            </div>
          </div>
        ) : (
          <p className="flex w-full items-center justify-center rounded-[12px] border border-dashed border-hc-border bg-hc-surface-2 p-6 text-center text-sm text-hc-muted" style={{ minHeight: 160 }}>
            {t('aparienciaTienda.vista.sinTema')}
          </p>
        )}
      </div>
    </section>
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
