import { describe, expect, it } from 'vitest'
import { destinoTab, esOtraCapa } from './focoAtrapado'

describe('esOtraCapa', () => {
  const panel = {} as Node
  const capa = (envuelve: boolean) => ({ contains: (n: Node) => envuelve && n === panel })

  it('el diálogo que envuelve al panel atrapado es el mismo diálogo (hoja de la factura en celular)', () => {
    expect(esOtraCapa(capa(true), panel)).toBe(false)
  })

  it('un diálogo aparte encima sí es otra capa', () => {
    expect(esOtraCapa(capa(false), panel)).toBe(true)
  })

  it('sin diálogo, o siendo el propio panel, no hay otra capa', () => {
    expect(esOtraCapa(null, panel)).toBe(false)
    const propio = capa(false)
    expect(esOtraCapa(propio, propio as unknown as Node)).toBe(false)
  })
})

describe('destinoTab', () => {
  it('sin controles no mueve el foco', () => {
    expect(destinoTab(0, -1, false)).toBeNull()
    expect(destinoTab(0, -1, true)).toBeNull()
  })

  it('desde fuera o desde el contenedor entra por el primero (Tab) o el último (Mayús+Tab)', () => {
    expect(destinoTab(3, -1, false)).toBe(0)
    expect(destinoTab(3, -1, true)).toBe(2)
  })

  it('da la vuelta en los extremos', () => {
    expect(destinoTab(3, 2, false)).toBe(0)
    expect(destinoTab(3, 0, true)).toBe(2)
    expect(destinoTab(1, 0, false)).toBe(0)
  })

  it('en el medio deja que el navegador avance', () => {
    expect(destinoTab(3, 1, false)).toBeNull()
    expect(destinoTab(3, 1, true)).toBeNull()
    expect(destinoTab(3, 0, false)).toBeNull()
  })
})
