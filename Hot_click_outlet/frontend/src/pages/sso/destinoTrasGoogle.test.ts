import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { destinoTrasGoogle } from './destinoTrasGoogle'

describe('destinoTrasGoogle', () => {
  // La decisión ya no depende de la cuenta: nueva, con negocio o existente, todas entran a la portada.
  it.each([
    ['cuenta nueva (USUARIO_FINAL sin empresa)'],
    ['cuenta con negocio (EMPRENDEDOR con empresa)'],
    ['cuenta existente de comprador'],
  ])('%s → portada', () => {
    expect(destinoTrasGoogle()).toBe('/')
  })

  it('SSOComplete usa la función y ya no manda a /registrar-negocio', () => {
    const fuente = readFileSync(resolve(__dirname, '../SSOComplete.tsx'), 'utf8')
    expect(fuente).toContain('destinoTrasGoogle()')
    expect(fuente).toContain('signOut({ redirectUrl: destino })')
    expect(fuente).not.toContain('/registrar-negocio')
  })
})
