/**
 * Capa global de interacción de la tienda pública (marketplace `.hc-figma-ui` y tiendas `.hc-tenant-theme`):
 * onda (ripple) desde el punto de contacto, botones magnéticos, tilt 3D, sacudida en errores y confeti.
 * Nada de esto bloquea ni retrasa la acción: todo es decorativo, con `pointer-events: none`, y se apaga con
 * `prefers-reduced-motion` o el interruptor `html.reduce-motion`.
 */

const AMBITO = '.hc-figma-ui, .hc-tenant-theme'
const CLICABLE = 'button, a[href], [role="button"], [role="tab"], [role="menuitem"], [role="switch"], summary'
const MAX_ANCHO_ONDA = 640
const MAX_ALTO_ONDA = 420

export function sinMovimiento(): boolean {
  return globalThis.matchMedia?.('(prefers-reduced-motion: reduce)').matches === true
    || document.documentElement.classList.contains('reduce-motion')
}

/** ¿Merece onda este elemento? Descarta deshabilitados, velos a pantalla completa y áreas enormes. */
export function admiteOnda(el: Element, caja: { width: number; height: number }): boolean {
  if (el.matches(':disabled, [aria-disabled="true"], .hc-sin-onda, .inset-0')) return false
  if (!el.closest(AMBITO)) return false
  return caja.width > 8 && caja.height > 8 && caja.width <= MAX_ANCHO_ONDA && caja.height <= MAX_ALTO_ONDA
}

/** Diámetro de la onda: cubre la esquina más lejana desde el punto de contacto. */
export function diametroOnda(caja: { width: number; height: number }, x: number, y: number): number {
  const dx = Math.max(x, caja.width - x)
  const dy = Math.max(y, caja.height - y)
  return Math.ceil(Math.hypot(dx, dy) * 2)
}

function onda(el: Element, e: PointerEvent): void {
  const r = el.getBoundingClientRect()
  if (!admiteOnda(el, r)) return
  const x = e.clientX - r.left
  const y = e.clientY - r.top
  const caja = document.createElement('span')
  caja.className = 'hc-onda-caja'
  caja.setAttribute('aria-hidden', 'true')
  const estilo = getComputedStyle(el)
  caja.style.cssText = `left:${r.left}px;top:${r.top}px;width:${r.width}px;height:${r.height}px;border-radius:${estilo.borderRadius};color:${estilo.color}`
  const d = diametroOnda(r, x, y)
  const circulo = document.createElement('span')
  circulo.className = 'hc-onda'
  circulo.style.cssText = `left:${x}px;top:${y}px;width:${d}px;height:${d}px`
  caja.appendChild(circulo)
  document.body.appendChild(caja)
  window.setTimeout(() => caja.remove(), 650)
}

let magnetico: HTMLElement | null = null
let tiltEl: HTMLElement | null = null

function soltarMagnetico() { if (magnetico) { magnetico.style.translate = ''; magnetico = null } }
function soltarTilt() { if (tiltEl) { tiltEl.style.removeProperty('--rx'); tiltEl.style.removeProperty('--ry'); tiltEl = null } }

function alMover(e: PointerEvent): void {
  if (e.pointerType !== 'mouse' || sinMovimiento()) return
  const objetivo = e.target as Element | null
  const mag = objetivo?.closest?.<HTMLElement>('.hc-brillo:not(:disabled)')
  if (mag !== magnetico) soltarMagnetico()
  if (mag) {
    const r = mag.getBoundingClientRect()
    mag.style.translate = `${((e.clientX - r.left) / r.width - 0.5) * 10}px ${((e.clientY - r.top) / r.height - 0.5) * 8}px`
    magnetico = mag
  }
  const t = objetivo?.closest?.<HTMLElement>('[data-tilt]')
  if (t !== tiltEl) soltarTilt()
  if (t) {
    const r = t.getBoundingClientRect()
    t.style.setProperty('--ry', `${((e.clientX - r.left) / r.width - 0.5) * 9}deg`)
    t.style.setProperty('--rx', `${-((e.clientY - r.top) / r.height - 0.5) * 9}deg`)
    tiltEl = t
  }
}

/** Sacude un elemento (error de formulario) y le quita la clase al terminar. */
export function sacudir(el: Element): void {
  if (sinMovimiento()) return
  el.classList.remove('hc-sacude')
  void (el as HTMLElement).offsetWidth
  el.classList.add('hc-sacude')
  el.addEventListener('animationend', () => el.classList.remove('hc-sacude'), { once: true })
}

const COLORES_CONFETI = ['#e5383b', '#1d4ed8', '#f4b400', '#16a34a', '#a855f7']

/** Confeti ligero (24 piezas, 1,1 s) desde el centro-alto de la pantalla. Se limpia solo. */
export function confeti(): void {
  if (sinMovimiento() || typeof document.body.animate !== 'function') return
  const x0 = window.innerWidth / 2
  const y0 = Math.min(220, window.innerHeight * 0.3)
  for (let i = 0; i < 24; i++) {
    const p = document.createElement('span')
    p.className = 'hc-confeti'
    p.setAttribute('aria-hidden', 'true')
    p.style.cssText = `left:${x0}px;top:${y0}px;background:${COLORES_CONFETI[i % COLORES_CONFETI.length]};border-radius:${i % 3 === 0 ? '9999px' : '2px'}`
    document.body.appendChild(p)
    const ang = (Math.PI * 2 * i) / 24
    const dx = Math.cos(ang) * (90 + (i % 5) * 28)
    const dy = Math.sin(ang) * (70 + (i % 4) * 22) - 40
    const a = p.animate([
      { transform: 'translate(0,0) rotate(0deg)', opacity: 1 },
      { transform: `translate(${dx}px, ${dy}px) rotate(${180 + i * 25}deg)`, opacity: 1, offset: 0.55 },
      { transform: `translate(${dx * 1.1}px, ${dy + 160}px) rotate(${360 + i * 30}deg)`, opacity: 0 },
    ], { duration: 1100, easing: 'cubic-bezier(0.2, 0.7, 0.3, 1)', fill: 'forwards' })
    a.addEventListener('finish', () => p.remove())
  }
}

/** Engancha los oyentes globales. Devuelve la función que los quita. */
export function iniciarInteracciones(): () => void {
  const alPresionar = (e: PointerEvent) => {
    if (e.button > 0 || sinMovimiento()) return
    const el = (e.target as Element | null)?.closest?.(CLICABLE)
    if (el) onda(el, e)
  }
  const alSalir = (e: PointerEvent) => {
    if (!(e.relatedTarget instanceof Node) || (magnetico && !magnetico.contains(e.relatedTarget))) soltarMagnetico()
    if (!(e.relatedTarget instanceof Node) || (tiltEl && !tiltEl.contains(e.relatedTarget))) soltarTilt()
  }
  document.addEventListener('pointerdown', alPresionar, { passive: true })
  document.addEventListener('pointermove', alMover, { passive: true })
  document.addEventListener('pointerout', alSalir, { passive: true })
  return () => {
    document.removeEventListener('pointerdown', alPresionar)
    document.removeEventListener('pointermove', alMover)
    document.removeEventListener('pointerout', alSalir)
  }
}
