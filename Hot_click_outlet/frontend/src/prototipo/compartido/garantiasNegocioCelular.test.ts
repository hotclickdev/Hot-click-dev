import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'

const leer = (ruta: string) => readFileSync(new URL(ruta, import.meta.url), 'utf8')
const src = () => leer('./GarantiasNegocio.tsx')

describe('Garantías del negocio en celular: letra y áreas de toque', () => {
  it('no queda texto menor a 12 px en la tarjeta', () => {
    const px = src().match(/text-\[(\d+)px\]/g) ?? []
    const tamaños = px.map((c) => Number(c.match(/\d+/)?.[0]))
    for (const tamaño of tamaños) expect(tamaño).toBeGreaterThanOrEqual(12)
  })

  it('el contador de abiertas y la etiqueta de estado usan 12 px (text-xs)', () => {
    const codigo = src()
    expect(codigo).toMatch(/bg-hc-warning-bg px-2\.5 py-1 text-xs font-semibold text-hc-warning/)
    expect(codigo).toMatch(/rounded-full px-2\.5 py-1 text-xs font-semibold \$\{CLASE_CHIP_GARANTIA/)
  })

  it('el enlace al pedido alcanza 44 px de alto (min-h-11) y su margen negativo no supera el gap-2', () => {
    const codigo = src()
    const enlace = codigo.match(/<Link to=\{hrefPedido[^>]*className="([^"]*)"/)
    expect(enlace).toBeTruthy()
    const clase = enlace?.[1] ?? ''
    expect(clase).toContain('text-xs')
    expect(clase).toContain('min-h-11')
    // El margen negativo (8 px) coincide con el gap-2: el área de toque no se solapa con el texto vecino.
    expect(clase).toContain('-my-2')
    expect(clase).not.toMatch(/-my-3/)
  })

  it('los dos campos (estado y nota) miden 16 px en celular y 14 px en computadora', () => {
    const codigo = src()
    const campos = codigo.match(/className="h-11 rounded-xl border[^"]*"/g) ?? []
    expect(campos).toHaveLength(2)
    for (const campo of campos) {
      expect(campo).toContain('text-base')
      expect(campo).toContain('md:text-sm')
      expect(campo).not.toMatch(/(?:^|\s)text-sm(?:\s|$)/)
    }
  })
})
