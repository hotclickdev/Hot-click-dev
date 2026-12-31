import type { CSSProperties } from 'react'

export type MmRect = {
  top: number
  left: number
  width: number
  height: number
}

const PAD = 8
const RADIO = 14

/**
 * Rectángulo del ancla `data-mm`, con padding para el hueco del overlay.
 */
export function rectDeAncla(ancla: string): MmRect | null {
  if (!ancla) return null
  const el = document.querySelector(`[data-mm="${CSS.escape(ancla)}"]`)
  if (!(el instanceof HTMLElement)) return null
  const r = el.getBoundingClientRect()
  if (r.width < 2 && r.height < 2) return null
  return {
    top: Math.max(0, r.top - PAD),
    left: Math.max(0, r.left - PAD),
    width: r.width + PAD * 2,
    height: r.height + PAD * 2,
  }
}

/**
 * Box-shadow que oscurece toda la pantalla excepto el hueco del target.
 * Usa --hc-overlay (claro/oscuro) para contraste del spotlight.
 */
export function sombraSpotlight(): string {
  return '0 0 0 9999px var(--hc-overlay)'
}

export function estiloHueco(rect: MmRect | null): CSSProperties {
  if (!rect) {
    return {
      position: 'fixed',
      inset: 0,
      pointerEvents: 'none',
      boxShadow: sombraSpotlight(),
    }
  }
  return {
    position: 'fixed',
    top: rect.top,
    left: rect.left,
    width: rect.width,
    height: rect.height,
    borderRadius: RADIO,
    boxShadow: sombraSpotlight(),
    pointerEvents: 'none',
    outline: '2px solid var(--hc-primary)',
    outlineOffset: 2,
  }
}

const MARGEN = 16
const SEPARACION = 12
const ANCHO_TOOLTIP = 320
/** Alto que se supone mientras no se ha medido la tarjeta. */
export const ALTO_TOOLTIP_ESTIMADO = 160

export type PosicionTooltip = { left: number; top: number }

/**
 * Dónde poner la tarjeta de la guía sin tapar el ancla (QA P2-17: tapaba botones).
 * Orden: debajo, arriba, y si el ancla ocupa casi toda la pantalla, la franja libre más grande
 * (nunca encima del ancla si existe una franja donde quepa). Sin ancla, arriba al centro.
 */
export function posicionTooltip(
  rect: MmRect | null,
  anchoVentana: number,
  altoVentana: number,
  altoTooltip: number = ALTO_TOOLTIP_ESTIMADO,
): PosicionTooltip {
  const ancho = Math.min(ANCHO_TOOLTIP, anchoVentana - MARGEN * 2)
  const centrado = (x: number) => Math.min(Math.max(MARGEN, x - ancho / 2), Math.max(MARGEN, anchoVentana - ancho - MARGEN))
  const maxTop = Math.max(MARGEN, altoVentana - altoTooltip - MARGEN)
  if (!rect) return { left: centrado(anchoVentana / 2), top: MARGEN }
  const left = centrado(rect.left + rect.width / 2)
  const finAncla = rect.top + rect.height
  const abajo = finAncla + SEPARACION
  if (abajo + altoTooltip + MARGEN <= altoVentana) return { left, top: abajo }
  const arriba = rect.top - SEPARACION - altoTooltip
  if (arriba >= MARGEN) return { left, top: arriba }
  // No cabe pegada al ancla: la franja libre más grande, arriba o abajo.
  const libreArriba = rect.top
  const libreAbajo = altoVentana - finAncla
  return { left, top: libreAbajo >= libreArriba ? maxTop : MARGEN }
}

export function estiloTooltip(rect: MmRect | null, altoTooltip: number = ALTO_TOOLTIP_ESTIMADO): CSSProperties {
  const { left, top } = posicionTooltip(rect, window.innerWidth, window.innerHeight, altoTooltip)
  return {
    position: 'fixed',
    left,
    top,
    width: `min(${ANCHO_TOOLTIP}px, calc(100vw - 2rem))`,
    zIndex: 101,
  }
}
