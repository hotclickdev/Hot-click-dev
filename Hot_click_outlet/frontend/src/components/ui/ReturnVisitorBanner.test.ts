import { afterAll, describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import i18n from '@/i18n'
import { textosAvisoVuelta } from './avisoVueltaTextos'

const aqui = dirname(fileURLToPath(import.meta.url))

async function textos(lng: string, days: number, conPedido: boolean, cantidad: number) {
  await i18n.changeLanguage(lng)
  return textosAvisoVuelta(i18n.t.bind(i18n), days, conPedido, cantidad)
}

/** H-82: el aviso de visitante recurrente salía en español aunque el idioma fuera en o pt. */
describe('ReturnVisitorBanner: textos traducidos', () => {
  afterAll(async () => { await i18n.changeLanguage('es') })

  it('es: mismos textos de antes, con singular y plural', async () => {
    expect(await textos('es', 0, true, 1)).toEqual({
      saludo: '¡Bienvenido de vuelta!',
      detalle: 'Tenés 1 producto en el pedido.',
      enlace: 'Ver pedido',
    })
    const varios = await textos('es', 5, false, 3)
    expect(varios.saludo).toBe('¡Volviste después de 5 días!')
    expect(varios.detalle).toBe('Tenés 3 productos en tus favoritos.')
    expect(varios.enlace).toBe('Ver favoritos')
    expect((await textos('es', 1, true, 2)).saludo).toBe('¡Volviste! Te extrañamos.')
  })

  it('en: sin español', async () => {
    expect(await textos('en', 4, true, 2)).toEqual({
      saludo: "You're back after 4 days!",
      detalle: 'You have 2 products in your order.',
      enlace: 'View order',
    })
    expect((await textos('en', 0, false, 1)).detalle).toBe('You have 1 product in your favorites.')
  })

  it('pt: sin español', async () => {
    expect(await textos('pt', 3, false, 1)).toEqual({
      saludo: 'Você voltou depois de 3 dias!',
      detalle: 'Você tem 1 produto nos seus favoritos.',
      enlace: 'Ver favoritos',
    })
    expect((await textos('pt', 2, true, 4)).detalle).toBe('Você tem 4 produtos no pedido.')
  })

  it('el componente ya no trae textos en español escritos en el código', () => {
    const fuente = readFileSync(resolve(aqui, 'ReturnVisitorBanner.tsx'), 'utf8')
    for (const literal of ['Volviste', 'Tenés', 'Ver pedido', 'Ver favoritos', 'aria-label="Cerrar"']) {
      expect(fuente).not.toContain(literal)
    }
  })
})
