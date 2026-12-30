import { Fragment, type CSSProperties, type ElementType } from 'react'

/** Título cuyas palabras suben escalonadas desde una máscara al aparecer en pantalla (familia «palabras»). */
export default function PalabrasSube({ texto, como: Etiqueta = 'span', className = '', id }: { texto: string; como?: ElementType; className?: string; id?: string }) {
  return (
    <Etiqueta id={id} aria-label={texto} className={`hc-observa ${className}`}>
      {texto.split(' ').map((palabra, i, todas) => (
        <Fragment key={`${palabra}-${i}`}>
          <span aria-hidden="true" className="hc-palabra-caja">
            <span className="hc-palabra inline-block" style={{ '--hc-p': i } as CSSProperties}>{palabra}</span>
          </span>
          {i < todas.length - 1 ? ' ' : ''}
        </Fragment>
      ))}
    </Etiqueta>
  )
}
