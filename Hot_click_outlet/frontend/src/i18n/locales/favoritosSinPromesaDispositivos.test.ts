import { describe, expect, it } from 'vitest'
import es from './es.json'
import en from './en.json'
import pt from './pt.json'

/**
 * H-64: el login prometía «Guardá favoritos en todos tus dispositivos», pero los favoritos
 * no se sincronizan entre equipos. Ningún texto de favoritos puede prometer eso.
 */
describe('login.beneficio3: favoritos sin promesa de sincronizar dispositivos', () => {
  const casos = [
    ['es', es.login.beneficio3, /dispositivo/i],
    ['en', en.login.beneficio3, /device/i],
    ['pt', pt.login.beneficio3, /dispositivo/i],
  ] as const

  it.each(casos)('%s', (_lng, texto, prohibido) => {
    expect(texto).toBeTruthy()
    expect(texto).not.toMatch(prohibido)
  })

  it('es: texto acordado con el dueño', () => {
    expect(es.login.beneficio3).toBe('Guardá tus favoritos para tu próxima compra')
  })
})
