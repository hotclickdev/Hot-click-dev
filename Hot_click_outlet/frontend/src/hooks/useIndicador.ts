import { useLayoutEffect, type RefObject } from 'react'

/**
 * Indicador deslizante: mide el elemento activo (`[data-activo="true"]`) dentro del contenedor y publica
 * `--ind-x`, `--ind-w` y `--ind-on` en él; `.hc-indicador` (index.css) se mueve con transform. El contenedor debe ser `relative`
 * (o `fixed`/`absolute`) para que `offsetLeft` se mida contra él.
 */
export function useIndicador(contenedor: RefObject<HTMLElement | null>): void {
  useLayoutEffect(() => {
    const cont = contenedor.current
    if (!cont) return undefined
    const medir = () => {
      const activo = cont.querySelector<HTMLElement>('[data-activo="true"]')
      if (!activo) { cont.style.setProperty('--ind-on', '0'); return }
      cont.style.setProperty('--ind-x', `${activo.offsetLeft}px`)
      cont.style.setProperty('--ind-w', `${activo.offsetWidth}px`)
      cont.style.setProperty('--ind-on', '1')
    }
    medir()
    const ro = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(medir)
    ro?.observe(cont)
    return () => ro?.disconnect()
  })
}
