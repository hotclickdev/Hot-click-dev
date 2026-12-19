/**
 * Movimiento de la tienda pública: un solo lugar para la lógica (los tiempos y curvas viven en `index.css`, `--hc-mo-*`).
 *
 * - `.hc-reveal` en un elemento = entra con fade + desplazamiento corto al aparecer en pantalla (carga y scroll).
 *   `--hc-i` en `style` fija el escalón; sin él, el escalón es la posición dentro del grupo que aparece junto.
 * - Solo se esconde algo si `html.hc-mo` está puesta: la ponemos aquí solo cuando hay IntersectionObserver y el
 *   visitante no pidió reducir movimiento. Sin eso (o con el interruptor de accesibilidad) todo se ve de una vez.
 */

export const TOPE_ESCALON = 8

/** Escalón de cada elemento que aparece en el mismo lote: 0, 1, 2… con tope, para que no tarde en listas largas. */
export function escalonDelLote(posicion: number): number {
  return Math.max(0, Math.min(posicion, TOPE_ESCALON))
}

export function prefiereMenosMovimiento(): boolean {
  return globalThis.matchMedia?.('(prefers-reduced-motion: reduce)').matches === true
    || document.documentElement.classList.contains('reduce-motion')
}

let iniciado = false

/** Arranca la revelación al hacer scroll. Idempotente; devuelve una función para detenerla (pruebas). */
export function iniciarMovimiento(): () => void {
  if (iniciado || typeof IntersectionObserver === 'undefined' || typeof MutationObserver === 'undefined') return () => undefined
  iniciado = true
  const html = document.documentElement
  html.classList.add('hc-mo')

  const io = new IntersectionObserver((entradas) => {
    let n = 0
    for (const e of entradas) {
      if (!e.isIntersecting) continue
      const el = e.target as HTMLElement
      if (!el.style.getPropertyValue('--hc-i')) el.style.setProperty('--hc-i', String(escalonDelLote(n++)))
      el.classList.add('hc-reveal-in')
      io.unobserve(el)
    }
  }, { rootMargin: '0px 0px -6% 0px', threshold: 0.05 })

  const observar = (raiz: ParentNode) => {
    if (raiz instanceof Element && raiz.matches('.hc-reveal:not(.hc-reveal-in)')) io.observe(raiz)
    raiz.querySelectorAll?.('.hc-reveal:not(.hc-reveal-in)').forEach((el) => io.observe(el))
  }

  let pendiente = false
  const nuevos = new Set<Node>()
  const mo = new MutationObserver((cambios) => {
    for (const c of cambios) c.addedNodes.forEach((n) => { if (n.nodeType === 1) nuevos.add(n) })
    if (pendiente || nuevos.size === 0) return
    pendiente = true
    requestAnimationFrame(() => {
      pendiente = false
      nuevos.forEach((n) => { if (n.isConnected) observar(n as Element) })
      nuevos.clear()
    })
  })
  observar(document)
  mo.observe(document.body, { childList: true, subtree: true })

  return () => { mo.disconnect(); io.disconnect(); html.classList.remove('hc-mo'); iniciado = false }
}
