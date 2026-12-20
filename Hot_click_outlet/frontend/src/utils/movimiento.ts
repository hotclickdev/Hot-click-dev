/**
 * Movimiento de la tienda pública: un solo lugar para la lógica (los tiempos y curvas viven en `index.css`, `--hc-mo-*`).
 *
 * - `.hc-reveal` en un elemento = entra con fade + desplazamiento corto al aparecer en pantalla (carga y scroll).
 *   `--hc-i` en `style` fija el escalón; sin él, el escalón es la posición dentro del grupo que aparece junto.
 * - Solo se esconde algo si `html.hc-mo` está puesta: la ponemos aquí solo cuando hay IntersectionObserver y el
 *   visitante no pidió reducir movimiento. Sin eso (o con el interruptor de accesibilidad) todo se ve de una vez.
 */

/** Suavizado de salida de las cifras que cuentan: arranca rápido y frena al llegar. */
export function avanceCifra(t: number): number {
  const x = Math.min(1, Math.max(0, t))
  return 1 - (1 - x) ** 3
}

const SELECTOR = ':is(.hc-reveal, .hc-observa):not(.hc-reveal-in)'

export const TOPE_ESCALON = 8

/** Escalón de cada elemento que aparece en el mismo lote: 0, 1, 2… con tope, para que no tarde en listas largas. */
export function escalonDelLote(posicion: number): number {
  return Math.max(0, Math.min(posicion, TOPE_ESCALON))
}

/** Escalón radial: 0 en el centro de la grilla, hasta 6 en las esquinas (las tarjetas «salen» del centro). */
export function escalonRadial(el: HTMLElement): number {
  const padre = el.parentElement
  if (!padre) return 0
  const p = padre.getBoundingClientRect()
  const r = el.getBoundingClientRect()
  const dx = r.left + r.width / 2 - (p.left + p.width / 2)
  const dy = r.top + r.height / 2 - (p.top + p.height / 2)
  const max = Math.hypot(p.width / 2, p.height / 2) || 1
  return Math.round(Math.min(1, Math.hypot(dx, dy) / max) * 6)
}

export function prefiereMenosMovimiento(): boolean {
  return globalThis.matchMedia?.('(prefers-reduced-motion: reduce)').matches === true
    || document.documentElement.classList.contains('reduce-motion')
}

export type Caja = { x: number; y: number; w: number; h: number }

/** Desplazamiento y escala final de la foto que vuela desde `origen` hasta el centro de `destino`. */
export function rutaVuelo(origen: Caja, destino: Caja): { dx: number; dy: number; escala: number; alto: number } {
  const dx = destino.x + destino.w / 2 - (origen.x + origen.w / 2)
  const dy = destino.y + destino.h / 2 - (origen.y + origen.h / 2)
  const escala = Math.max(0.08, Math.min(0.3, destino.w / Math.max(origen.w, 1)))
  // Sube un poco antes de caer al carrito: arco suave.
  return { dx, dy, escala, alto: Math.min(90, Math.abs(dy) * 0.35 + 30) }
}

const DURACION_VUELO = 720

function cajaDe(el: Element): Caja {
  const r = el.getBoundingClientRect()
  return { x: r.left, y: r.top, w: r.width, h: r.height }
}

function destinoCarrito(): HTMLElement | null {
  const todos = document.querySelectorAll<HTMLElement>('[data-carrito-destino]')
  return [...todos].find((el) => el.getBoundingClientRect().width > 0) ?? null
}

/** La foto del producto vuela hasta el ícono del carrito (clon fijo animado con transform). Sin movimiento: no hace nada. */
export function volarAlCarrito(boton: Element): void {
  if (prefiereMenosMovimiento() || typeof document.body.animate !== 'function') return
  const contenedor = boton.closest('article, [data-volar-contenedor]') ?? document
  const foto = contenedor === document
    ? document.querySelector<HTMLImageElement>('[data-volar-img] img')
    : (contenedor as Element).querySelector<HTMLImageElement>('img')
  const destino = destinoCarrito()
  if (!foto || !destino || !foto.currentSrc) return
  const origen = cajaDe(foto)
  if (origen.w < 8 || origen.h < 8) return
  const { dx, dy, escala, alto } = rutaVuelo(origen, cajaDe(destino))
  const clon = document.createElement('img')
  clon.src = foto.currentSrc
  clon.alt = ''
  clon.className = 'hc-vuelo'
  clon.style.cssText = `left:${origen.x}px;top:${origen.y}px;width:${origen.w}px;height:${origen.h}px`
  document.body.appendChild(clon)
  const html = document.documentElement
  html.classList.add('hc-volando')
  const anim = clon.animate([
    { transform: 'translate(0,0) scale(1)', opacity: 1 },
    { transform: `translate(${dx * 0.45}px, ${dy * 0.45 - alto}px) scale(${(1 + escala) / 2})`, opacity: 1, offset: 0.5 },
    { transform: `translate(${dx}px, ${dy}px) scale(${escala})`, opacity: 0.35 },
  ], { duration: DURACION_VUELO, easing: 'cubic-bezier(0.5, 0, 0.2, 1)', fill: 'forwards' })
  const fin = () => { clon.remove(); window.setTimeout(() => html.classList.remove('hc-volando'), 60) }
  anim.addEventListener('finish', fin)
  anim.addEventListener('cancel', fin)
}

import { iniciarInteracciones, sacudir } from './interacciones'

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
      if (el.classList.contains('hc-v-centro')) el.style.setProperty('--hc-i', String(escalonRadial(el)))
      else if (!el.style.getPropertyValue('--hc-i')) el.style.setProperty('--hc-i', String(escalonDelLote(n++)))
      el.classList.add('hc-reveal-in')
      io.unobserve(el)
    }
  }, { rootMargin: '0px 0px -6% 0px', threshold: 0.05 })

  const observar = (raiz: ParentNode) => {
    if (raiz instanceof Element && raiz.matches(SELECTOR)) io.observe(raiz)
    raiz.querySelectorAll?.(SELECTOR).forEach((el) => io.observe(el))
  }

  let pendiente = false
  const nuevos = new Set<Node>()
  const mo = new MutationObserver((cambios) => {
    for (const c of cambios) {
      // React reutiliza el mismo <div> del esqueleto y solo le cambia `className`: ahí `hc-reveal` aparece sin nodo nuevo.
      if (c.type === 'attributes') { if (c.target.nodeType === 1) nuevos.add(c.target); continue }
      c.addedNodes.forEach((n) => {
        if (n.nodeType !== 1) return
        nuevos.add(n)
        const el = n as Element
        if (el.closest('.hc-figma-ui, .hc-tenant-theme')) el.querySelectorAll('[role="alert"]').forEach(sacudir)
        if (el.matches('[role="alert"]') && el.closest('.hc-figma-ui, .hc-tenant-theme')) sacudir(el)
      })
    }
    if (pendiente || nuevos.size === 0) return
    pendiente = true
    requestAnimationFrame(() => {
      pendiente = false
      nuevos.forEach((n) => { if (n.isConnected) observar(n as Element) })
      nuevos.clear()
    })
  })
  // Cualquier botón con data-volar hace volar su foto al carrito (en captura: antes de que React re-renderice el contador).
  const alClic = (e: MouseEvent) => {
    const boton = (e.target as Element | null)?.closest?.('[data-volar]')
    if (boton && !(boton as HTMLButtonElement).disabled) volarAlCarrito(boton)
  }
  document.addEventListener('click', alClic, true)
  observar(document)
  mo.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['class'] })
  const quitarInteracciones = iniciarInteracciones()

  return () => { quitarInteracciones(); document.removeEventListener('click', alClic, true); mo.disconnect(); io.disconnect(); html.classList.remove('hc-mo'); iniciado = false }
}
