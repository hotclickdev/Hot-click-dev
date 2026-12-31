import { useEffect, useRef, useState, type ReactNode } from 'react'
import { NavLink } from 'react-router-dom'
import { IconoDominio } from './iconos'

/*
 * Piezas de la consola (Fase 6): tarjeta, chips de estado, resumen de cifras,
 * listas de salud, barras de avance, pestañas y panel lateral del prototipo
 * aprobado. Solo estilos y estructura: ninguna pieza llama a la API.
 */

export const FOCO = 'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600'

export const TARJETA = 'rounded-[14px] border border-hc-n-200 bg-hc-surface p-4'
export const TITULO = 'font-display text-base font-bold leading-[22px] text-hc-n-900'
export const SUBTITULO = 'text-sm text-hc-n-600'
/* Fondo con --hc-primary-boton (no el Rojo Hot): blanco a 5,2:1 o más en reposo, hover, activo e inactivo. */
export const BOTON_PRIMARIO = `inline-flex min-h-11 items-center justify-center gap-2 rounded-[12px] border border-hc-primary-boton bg-hc-primary-boton px-4 text-sm font-semibold text-white transition hover:border-hc-primary-boton-hover hover:bg-hc-primary-boton-hover active:border-hc-primary-boton-press active:bg-hc-primary-boton-press disabled:cursor-not-allowed disabled:border-hc-primary-boton-inactivo disabled:bg-hc-primary-boton-inactivo ${FOCO}`
export const BOTON_SECUNDARIO = `inline-flex min-h-11 items-center justify-center gap-2 rounded-[12px] border border-hc-n-200 bg-hc-surface px-4 text-sm font-semibold text-hc-n-900 transition hover:border-hc-n-400 disabled:cursor-not-allowed disabled:opacity-60 ${FOCO}`
export const BOTON_AZUL = `inline-flex min-h-11 items-center justify-center gap-2 rounded-[12px] border border-hc-blue-100 bg-hc-blue-50 px-4 text-sm font-semibold text-hc-blue-600 transition hover:border-hc-blue-600 disabled:cursor-not-allowed disabled:opacity-60 ${FOCO}`
export const CAMPO = 'min-h-11 w-full rounded-[12px] border border-hc-n-200 bg-hc-surface px-3 text-sm text-hc-n-900 outline-none focus:border-hc-blue-600 focus:shadow-[0_0_0_3px_var(--color-hc-blue-100)]'

/* Tabla del prototipo: caja con scroll propio, cabecera gris y cifras alineadas a la derecha. */
export const TABLA_CAJA = 'overflow-x-auto rounded-[14px] border border-hc-n-200 bg-hc-surface'
export const TABLA = 'w-full border-collapse text-left text-sm'
export const TH = 'whitespace-nowrap border-b border-hc-n-200 bg-hc-n-50 px-3.5 py-2.5 text-xs font-semibold text-hc-n-600'
export const TD = 'whitespace-nowrap border-b border-hc-n-200 px-3.5 py-2.5'

export function MarcoIcono({ id }: { id: string }) {
  return (
    <span className="grid size-10 shrink-0 place-items-center rounded-[12px] bg-hc-blue-50 text-hc-blue-600">
      <IconoDominio id={id} />
    </span>
  )
}

const TONO_CHIP = {
  neutro: 'border-hc-n-200 bg-hc-n-100 text-hc-n-600',
  ok: 'border-transparent bg-hc-success-bg text-hc-success-text',
  alerta: 'border-transparent bg-hc-danger-bg text-hc-primary-text',
  aviso: 'border-transparent bg-hc-warning-bg text-hc-warning',
  azul: 'border-hc-blue-100 bg-hc-blue-50 text-hc-blue-600',
} as const

export type TonoChip = keyof typeof TONO_CHIP

export function Chip({ children, tono = 'neutro' }: { children: ReactNode; tono?: TonoChip }) {
  return (
    <span className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-full border px-2.5 py-0.5 text-xs font-semibold ${TONO_CHIP[tono]}`}>
      {children}
    </span>
  )
}

/** Cifra del resumen: etiqueta gris, número grande en Sora y una nota opcional. */
export function Metrica({ icono, etiqueta, valor, nota, tono }: {
  icono?: string
  etiqueta: string
  valor: string
  nota?: string
  tono?: 'sube' | 'baja' | 'neutro'
}) {
  const color = tono === 'sube' ? 'text-hc-success-text' : tono === 'baja' ? 'text-hc-primary-text' : 'text-hc-n-600'
  return (
    <article className="flex min-w-0 items-start gap-3 rounded-[14px] border border-hc-n-200 bg-hc-surface px-3.5 py-3">
      {icono && <MarcoIcono id={icono} />}
      <span className="grid min-w-0 flex-1 gap-0.5">
        <span className="truncate text-sm text-hc-n-600">{etiqueta}</span>
        <span className="truncate font-display text-[22px] font-extrabold leading-7 tabular-nums text-hc-n-900">{valor}</span>
        {nota && <span className={`text-xs font-semibold ${color}`}>{nota}</span>}
      </span>
    </article>
  )
}

/** Rejilla de cifras: tantas columnas como quepan, nunca más angostas que 150 px. */
export function Resumen({ children, etiqueta }: { children: ReactNode; etiqueta?: string }) {
  return (
    <section aria-label={etiqueta} className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,150px),1fr))] gap-2.5">
      {children}
    </section>
  )
}

export function Encabezado({ titulo, detalle, marca, extra }: { titulo: string; detalle?: string; marca?: string; extra?: ReactNode }) {
  return (
    <div className="flex flex-wrap items-end justify-between gap-x-4 gap-y-2">
      <div className="min-w-0">
        <h1 className="font-display text-2xl font-extrabold leading-[30px] text-hc-n-900">{titulo}</h1>
        {detalle && <p className="mt-0.5 max-w-2xl text-sm text-hc-n-600">{detalle}</p>}
      </div>
      {marca && <p className="font-display text-[32px] font-extrabold leading-none tabular-nums text-hc-blue-600">{marca}</p>}
      {extra}
    </div>
  )
}

export function Marco({ principal, lado }: { principal: ReactNode; lado: ReactNode }) {
  return (
    <div className="grid items-start gap-4 xl:grid-cols-[minmax(0,1fr)_300px]">
      <div className="flex min-w-0 flex-col gap-4">{principal}</div>
      <div className="flex min-w-0 flex-col gap-3">{lado}</div>
    </div>
  )
}

/** Pestañas del prototipo (`.seg`): pastilla gris, la elegida en blanco. Se desliza si no cabe. */
export function Segmento({ opciones, valor, onChange, etiqueta }: {
  opciones: Array<{ id: string; label: string }>
  valor: string
  onChange: (id: string) => void
  etiqueta?: string
}) {
  return (
    <div className="max-w-full justify-self-start overflow-x-auto">
      <div className="inline-flex gap-0.5 rounded-[12px] bg-hc-n-100 p-1" role="tablist" aria-label={etiqueta}>
        {opciones.map((opcion) => (
          <button
            key={opcion.id}
            type="button"
            role="tab"
            aria-selected={valor === opcion.id}
            onClick={() => onChange(opcion.id)}
            className={`min-h-9 whitespace-nowrap rounded-[9px] px-3 text-sm font-semibold transition ${FOCO} ${valor === opcion.id
              ? 'bg-hc-surface text-hc-blue-600 shadow-[var(--hc-consola-sombra)]'
              : 'text-hc-n-600 hover:text-hc-n-900'}`}
          >
            {opcion.label}
          </button>
        ))}
      </div>
    </div>
  )
}

export type NivelSalud = 'ok' | 'alerta' | 'mal' | 'apagado'

const TONO_PUNTO: Record<NivelSalud, { texto: string; punto: string }> = {
  ok: { texto: 'text-hc-success-text', punto: 'bg-hc-success' },
  alerta: { texto: 'text-hc-warning', punto: 'bg-hc-warning' },
  mal: { texto: 'text-hc-primary-text', punto: 'bg-hc-primary' },
  apagado: { texto: 'text-hc-n-600', punto: 'bg-hc-n-400' },
}

/** Punto de color con texto: el estado nunca depende solo del color. */
export function EstadoPunto({ nivel, children }: { nivel: NivelSalud; children: ReactNode }) {
  const tono = TONO_PUNTO[nivel]
  return (
    <span className={`inline-flex items-center gap-1.5 whitespace-nowrap text-[13px] font-semibold ${tono.texto}`}>
      <i aria-hidden="true" className={`size-[9px] shrink-0 rounded-full ${tono.punto}`} />
      {children}
    </span>
  )
}

/** Fila de la lista de salud (`filaSalud`): nombre y detalle a la izquierda, estado a la derecha. */
export function FilaSalud({ nombre, detalle, nivel, estado, children }: {
  nombre: ReactNode
  detalle?: ReactNode
  nivel?: NivelSalud
  estado?: ReactNode
  children?: ReactNode
}) {
  return (
    <li className="flex items-center justify-between gap-3 border-t border-hc-n-200 py-[11px] first:border-t-0">
      <div className="min-w-0">
        <div className="font-semibold text-hc-n-900">{nombre}</div>
        {detalle && <div className="text-sm text-hc-n-600">{detalle}</div>}
      </div>
      {nivel && estado != null ? <EstadoPunto nivel={nivel}>{estado}</EstadoPunto> : children}
    </li>
  )
}

/** Lista de salud (`listaSalud`): tarjeta sin relleno vertical con filas separadas por una línea. */
export function ListaSalud({ titulo, children, accion }: { titulo?: string; children: ReactNode; accion?: ReactNode }) {
  return (
    <section className="rounded-[14px] border border-hc-n-200 bg-hc-surface">
      {titulo && (
        <div className="flex items-center justify-between gap-3 border-b border-hc-n-200 px-3.5 py-3">
          <h2 className={TITULO}>{titulo}</h2>
          {accion}
        </div>
      )}
      <ul className="grid px-3.5">{children}</ul>
    </section>
  )
}

/** Interruptor del prototipo (`.switch`): casilla nativa con forma de interruptor y su texto al lado. */
export function Interruptor({ titulo, detalle, checked, onChange, etiqueta }: {
  titulo: ReactNode
  detalle?: ReactNode
  checked: boolean
  onChange: (valor: boolean) => void
  etiqueta?: string
}) {
  return (
    <label className="flex cursor-pointer items-center justify-between gap-3 border-t border-hc-n-200 py-2.5 first:border-t-0">
      <span className="flex min-w-0 flex-col gap-0.5">
        <span className="text-[13px] font-semibold text-hc-n-900">{titulo}</span>
        {detalle && <span className="text-xs text-hc-n-600">{detalle}</span>}
      </span>
      <span className="relative h-6 w-[42px] shrink-0">
        <input
          type="checkbox"
          role="switch"
          aria-label={etiqueta}
          checked={checked}
          onChange={(evento) => onChange(evento.target.checked)}
          className="peer absolute inset-0 z-10 m-0 cursor-pointer opacity-0"
        />
        <i
          aria-hidden="true"
          className="absolute inset-0 rounded-full bg-hc-n-200 ring-1 ring-inset ring-[var(--hc-border-strong)] transition-colors after:absolute after:left-[3px] after:top-[3px] after:size-[18px] after:rounded-full after:bg-white after:shadow-[0_1px_3px_rgba(20,23,28,.25)] after:transition-transform peer-checked:bg-hc-success peer-checked:after:translate-x-[18px] peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-hc-blue-600 motion-reduce:transition-none motion-reduce:after:transition-none"
        />
      </span>
    </label>
  )
}

/** Barra de avance del prototipo (`.pista`): fondo gris y relleno azul, o rojo si se pasó. */
export function BarraAvance({ pct, etiqueta, valor, superado }: { pct: number; etiqueta: string; valor?: string; superado?: boolean }) {
  const ancho = Math.max(0, Math.min(100, Number.isFinite(pct) ? pct : 0))
  return (
    <div className="grid gap-1.5">
      <div className="flex items-baseline justify-between gap-3 text-[13px]">
        <span className="min-w-0 text-hc-n-600">{etiqueta}</span>
        <span className="whitespace-nowrap font-semibold tabular-nums text-hc-n-900">{valor ?? `${String(pct).replace('.', ',')} %`}</span>
      </div>
      <div
        className="h-2.5 overflow-hidden rounded-full bg-hc-n-100"
        role="progressbar"
        aria-label={etiqueta}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(ancho)}
      >
        <div className={`h-full rounded-full ${superado ? 'bg-hc-primary' : 'bg-hc-blue-600'}`} style={{ width: `${Math.max(ancho, ancho > 0 ? 3 : 0)}%` }} />
      </div>
    </div>
  )
}

const ENFOCABLES = 'a[href], button, input, select, textarea, [tabindex]:not([tabindex="-1"])'

/**
 * Panel lateral (`.panel`): entra desde la derecha sobre un velo. Cierra con Esc,
 * con el botón «Cerrar» o tocando el velo, y devuelve el foco a quien lo abrió.
 */
export function PanelLateral({ titulo, detalle, onCerrar, children }: {
  titulo: string
  detalle?: string
  onCerrar: () => void
  children: ReactNode
}) {
  const panel = useRef<HTMLElement>(null)
  const cerrar = useRef(onCerrar)
  useEffect(() => { cerrar.current = onCerrar }, [onCerrar])
  useEffect(() => {
    const previo = document.activeElement instanceof HTMLElement ? document.activeElement : null
    panel.current?.focus()
    function tecla(evento: KeyboardEvent) {
      if (evento.key === 'Escape') {
        cerrar.current()
        return
      }
      if (evento.key !== 'Tab' || !panel.current) return
      // Trampa de foco: el panel es modal, Tab y Mayús+Tab giran dentro de él.
      const enfocables = Array.from(panel.current.querySelectorAll<HTMLElement>(ENFOCABLES))
        .filter((nodo) => !nodo.hasAttribute('disabled') && nodo.getClientRects().length > 0)
      if (enfocables.length === 0) {
        evento.preventDefault()
        panel.current.focus()
        return
      }
      const primero = enfocables[0]
      const ultimo = enfocables[enfocables.length - 1]
      const activo = document.activeElement
      if (evento.shiftKey && (activo === primero || activo === panel.current)) {
        evento.preventDefault()
        ultimo.focus()
      } else if (!evento.shiftKey && (activo === ultimo || !panel.current.contains(activo))) {
        evento.preventDefault()
        primero.focus()
      }
    }
    document.addEventListener('keydown', tecla)
    return () => {
      document.removeEventListener('keydown', tecla)
      if (previo && previo !== document.body && previo.isConnected) previo.focus()
    }
  }, [])
  return (
    <>
      <div aria-hidden="true" className="fixed inset-0 z-40 bg-(--hc-overlay) motion-safe:animate-[hc-velo_.25s_ease-out]" onClick={onCerrar} />
      <aside
        ref={panel}
        role="dialog"
        aria-modal="true"
        aria-label={titulo}
        tabIndex={-1}
        className="fixed inset-y-0 right-0 z-50 grid w-[min(460px,100%)] content-start gap-3.5 overflow-y-auto border-l border-hc-n-200 bg-hc-surface px-4 pb-6 pt-[calc(18px+env(safe-area-inset-top,0px))] shadow-[-12px_0_40px_rgba(0,0,0,.18)] outline-none sm:px-[18px] motion-safe:animate-[hc-panel_.35s_cubic-bezier(.2,.7,.2,1)]"
      >
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <h2 className="font-display text-xl font-bold leading-[26px] text-hc-n-900">{titulo}</h2>
            {detalle && <p className="text-sm text-hc-n-600">{detalle}</p>}
          </div>
          <button type="button" className={`${BOTON_SECUNDARIO} min-h-10 px-3`} onClick={onCerrar}>Cerrar</button>
        </div>
        {children}
      </aside>
    </>
  )
}

export function Aviso({ children, tono = 'neutro' }: { children: ReactNode; tono?: 'neutro' | 'azul' | 'aviso' }) {
  const color = tono === 'azul'
    ? 'border-hc-blue-100 bg-hc-blue-50 text-hc-blue-600'
    : tono === 'aviso'
      ? 'border-transparent bg-hc-warning-bg text-hc-warning'
      : 'border-hc-n-200 bg-hc-surface text-hc-n-600'
  return <p className={`rounded-[14px] border px-4 py-3 text-sm ${color}`}>{children}</p>
}

export function Carga() {
  return (
    <div role="status" aria-live="polite" className="grid gap-2 rounded-[14px] border border-hc-n-200 bg-hc-surface p-4">
      <span className="sr-only">Cargando…</span>
      <span aria-hidden="true" className="h-3 w-1/3 animate-pulse rounded-full bg-hc-n-100 motion-reduce:animate-none" />
      <span aria-hidden="true" className="h-3 w-2/3 animate-pulse rounded-full bg-hc-n-100 motion-reduce:animate-none" />
    </div>
  )
}

export function EnlaceDominio({ to, children }: { to: string; children: string }) {
  return (
    <NavLink to={to} className={`rounded text-sm font-semibold text-hc-blue-600 hover:underline ${FOCO}`}>
      {children}
    </NavLink>
  )
}

export function FilaDecision({ titulo, meta, cita, icono = 'moderacion', onAprobar, onRechazar }: {
  titulo: string
  meta: string
  /** Texto que se está aprobando (p. ej. el comentario de un testimonio). */
  cita?: string
  icono?: string
  onAprobar: () => Promise<void>
  onRechazar: (motivo: string) => Promise<void>
}) {
  const [motivo, setMotivo] = useState('')
  const [ocupado, setOcupado] = useState(false)
  const [error, setError] = useState('')

  async function correr(accion: () => Promise<void>) {
    setOcupado(true)
    setError('')
    try {
      await accion()
    } catch (err) {
      console.error(err)
      setError('No se pudo guardar la decisión.')
    } finally {
      setOcupado(false)
    }
  }

  return (
    <article className={TARJETA}>
      <div className="flex items-start gap-3">
        <MarcoIcono id={icono} />
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-2">
            <h3 className={TITULO}>{titulo}</h3>
            <Chip tono="aviso">Pendiente</Chip>
          </div>
          <p className="mt-1 text-xs leading-5 text-hc-n-600">{meta}</p>
          {cita && (
            <blockquote className="mt-2 whitespace-pre-line break-words border-l-2 border-hc-n-200 pl-3 text-sm leading-6 text-hc-n-900">
              {cita}
            </blockquote>
          )}
        </div>
      </div>
      <label className="mt-3 block text-[13px] font-semibold text-hc-n-600">
        Motivo si rechazás
        <input value={motivo} onChange={(e) => setMotivo(e.target.value)} className={`mt-1 ${CAMPO}`} />
      </label>
      {error && <p className="mt-2 text-sm text-hc-primary-text">{error}</p>}
      <div className="mt-3 flex flex-wrap gap-2">
        <button type="button" className={BOTON_PRIMARIO} disabled={ocupado} onClick={() => void correr(onAprobar)}>
          Aprobar
        </button>
        <button
          type="button"
          className={BOTON_SECUNDARIO}
          disabled={ocupado || motivo.trim().length < 3}
          onClick={() => void correr(() => onRechazar(motivo.trim()))}
        >
          Rechazar
        </button>
      </div>
    </article>
  )
}
