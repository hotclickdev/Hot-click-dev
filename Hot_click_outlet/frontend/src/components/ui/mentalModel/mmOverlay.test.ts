import { describe, expect, it } from 'vitest'
import { posicionTooltip, type MmRect } from './mmOverlay'

const VENTANA = { ancho: 390, alto: 800 }
const ALTO = 160

function cruza(top: number, rect: MmRect): boolean {
  return top < rect.top + rect.height && top + ALTO > rect.top
}

describe('posicionTooltip (QA P2-17: la guía no debe tapar el botón señalado)', () => {
  it('va debajo del ancla si cabe', () => {
    const rect = { top: 100, left: 20, width: 200, height: 48 }
    const p = posicionTooltip(rect, VENTANA.ancho, VENTANA.alto, ALTO)
    expect(p.top).toBe(160)
    expect(cruza(p.top, rect)).toBe(false)
  })

  it('va arriba del ancla si abajo no cabe (botón al pie de la pantalla)', () => {
    const rect = { top: 700, left: 20, width: 350, height: 48 }
    const p = posicionTooltip(rect, VENTANA.ancho, VENTANA.alto, ALTO)
    expect(cruza(p.top, rect)).toBe(false)
    expect(p.top + ALTO).toBeLessThanOrEqual(rect.top)
  })

  it('si el ancla ocupa casi toda la pantalla usa la franja libre más grande y queda dentro de la ventana', () => {
    const rect = { top: 40, left: 0, width: 390, height: 700 }
    const p = posicionTooltip(rect, VENTANA.ancho, VENTANA.alto, ALTO)
    expect(p.top).toBeGreaterThanOrEqual(16)
    expect(p.top + ALTO).toBeLessThanOrEqual(VENTANA.alto - 16)
  })

  it('sin ancla va arriba al centro, no en medio de la pantalla', () => {
    const p = posicionTooltip(null, 1280, 720, ALTO)
    expect(p.top).toBe(16)
    expect(p.left).toBe((1280 - 320) / 2)
  })

  it('no se sale por los lados', () => {
    const rect = { top: 100, left: 0, width: 40, height: 40 }
    const p = posicionTooltip(rect, VENTANA.ancho, VENTANA.alto, ALTO)
    expect(p.left).toBeGreaterThanOrEqual(16)
    expect(p.left + 320).toBeLessThanOrEqual(VENTANA.ancho)
  })
})
