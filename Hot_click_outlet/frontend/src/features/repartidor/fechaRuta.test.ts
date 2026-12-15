import { describe, expect, it } from 'vitest'
import { fechaRuta } from './rutasReparto'

describe('S-045: fecha de la ruta del repartidor', () => {
  it('no sale en ISO y respeta el idioma', () => {
    const es = fechaRuta('2026-12-14', 'es')
    const en = fechaRuta('2026-12-14', 'en')
    const pt = fechaRuta('2026-12-14', 'pt')
    for (const texto of [es, en, pt]) {
      expect(texto).not.toBe('2026-12-14')
      expect(texto).toContain('14')
    }
    expect(en).toMatch(/Dec/)
    expect(pt).toMatch(/dez/i)
  })

  it('arma el día local: no se corre al día anterior', () => {
    expect(fechaRuta('2026-01-01', 'en')).toContain('Jan 1')
  })

  it('deja el valor tal cual si no es una fecha', () => {
    expect(fechaRuta('mañana', 'es')).toBe('mañana')
    expect(fechaRuta('', 'es')).toBe('')
  })
})
