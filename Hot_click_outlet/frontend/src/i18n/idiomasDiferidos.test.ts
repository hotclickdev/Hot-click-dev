import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import i18n, { backendIdiomasDiferidos } from './index'

const aqui = dirname(fileURLToPath(import.meta.url))

/** QA 30-nov, M4: solo es va en el JS inicial; en y pt se bajan al elegirlos. */
describe('i18n: en y pt se cargan diferidos', () => {
  it('index.ts no importa en.json ni pt.json de forma estática', () => {
    const fuente = readFileSync(resolve(aqui, 'index.ts'), 'utf8')
    expect(fuente).not.toMatch(/^import .* from '\.\/locales\/(en|pt)\.json'/m)
    expect(fuente).toContain("import('./locales/en.json')")
    expect(fuente).toContain("import('./locales/pt.json')")
  })

  it('el backend diferido entrega en y pt, y nada para es (ya viene en el bundle)', async () => {
    const leer = (lng: string) => new Promise<Record<string, unknown>>((ok, mal) => {
      backendIdiomasDiferidos.read(lng, 'translation', (err, datos) => (err ? mal(err) : ok(datos as Record<string, unknown>)))
    })
    const en = await leer('en')
    const pt = await leer('pt')
    expect((en.payment as { revision: { recibido: string } }).revision.recibido).toBe('Order received')
    expect((pt.payment as { revision: { recibido: string } }).revision.recibido).toBe('Pedido recebido')
    expect(await leer('es')).toEqual({})
  })

  it('changeLanguage cambia a en y pt y vuelve a es', async () => {
    await i18n.changeLanguage('en')
    expect(i18n.t('payment.revision.recibido')).toBe('Order received')
    await i18n.changeLanguage('pt')
    expect(i18n.t('payment.revision.recibido')).toBe('Pedido recebido')
    await i18n.changeLanguage('es')
    expect(i18n.t('payment.revision.recibido')).toBe('Pedido recibido')
  })
})
