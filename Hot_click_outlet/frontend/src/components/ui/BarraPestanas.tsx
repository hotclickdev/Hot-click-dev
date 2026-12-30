import { useRef, type KeyboardEvent } from 'react'

type Props<T extends string> = Readonly<{
  pestanas: readonly T[]
  activa: T
  /** Se llama al elegir una pestaña (clic o teclado). */
  onElegir: (p: T) => void
  /** Prefijo de los ids: `${idPrefijo}-tab-${p}` y `${idPrefijo}-panel-${p}` (el panel lo pinta quien usa la barra). */
  idPrefijo: string
  etiqueta: string
  textoDe: (p: T) => string
}>

/**
 * Barra de pestañas accesible (`role="tablist"`): flechas, Inicio y Fin mueven y enfocan la pestaña; solo la activa entra por Tab.
 * Comparten esta barra las pantallas con pestañas por `?tab=` («Tienda», «Mi dinero y plan»).
 */
export default function BarraPestanas<T extends string>({ pestanas, activa, onElegir, idPrefijo, etiqueta, textoDe }: Props<T>) {
  const refs = useRef<Partial<Record<T, HTMLButtonElement | null>>>({})

  function elegir(p: T) {
    onElegir(p)
    refs.current[p]?.focus()
  }

  function alTeclear(e: KeyboardEvent<HTMLButtonElement>, i: number) {
    const paso = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0
    const destino = e.key === 'Home' ? 0 : e.key === 'End' ? pestanas.length - 1 : i + paso
    if (destino === i && e.key !== 'Home' && e.key !== 'End') return
    const siguiente = pestanas[(destino + pestanas.length) % pestanas.length]
    if (!siguiente) return
    e.preventDefault()
    elegir(siguiente)
  }

  return (
    <div role="tablist" aria-label={etiqueta} className="mt-5 flex gap-1 overflow-x-auto border-b border-hc-border">
      {pestanas.map((p, i) => (
        <button
          key={p}
          ref={(el) => { refs.current[p] = el }}
          type="button"
          role="tab"
          id={`${idPrefijo}-tab-${p}`}
          aria-selected={p === activa}
          aria-controls={`${idPrefijo}-panel-${p}`}
          tabIndex={p === activa ? 0 : -1}
          onClick={() => elegir(p)}
          onKeyDown={(e) => alTeclear(e, i)}
          className={`min-h-11 shrink-0 border-b-2 px-4 text-sm font-semibold ${p === activa ? 'border-hc-accent text-hc-text' : 'border-transparent text-hc-muted hover:text-hc-text'}`}
        >
          {textoDe(p)}
        </button>
      ))}
    </div>
  )
}
