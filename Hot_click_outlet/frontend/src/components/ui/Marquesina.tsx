import type { ReactNode } from 'react'

/** Cinta horizontal infinita (se pausa al pasar el cursor). Decorativa: la copia es aria-hidden. */
export default function Marquesina({ items, className = '' }: { items: ReactNode[]; className?: string }) {
  const fila = (copia: number) => items.map((it, i) => <span key={`${copia}-${i}`} className="mx-6 inline-flex shrink-0 items-center gap-2 whitespace-nowrap">{it}</span>)
  return (
    <div className={`hc-marquesina ${className}`} aria-hidden="true">
      <div className="hc-marquesina-pista">{fila(0)}{fila(1)}</div>
    </div>
  )
}
