import { describe, expect, it } from 'vitest'
import { hrefCanonicalCatalogo } from './canonicalCatalogo'

describe('hrefCanonicalCatalogo', () => {
  it('la página de una marca tiene su propia canónica', () => {
    expect(hrefCanonicalCatalogo('7')).toBe('https://hotclick.lat/productos?marcaId=7')
  })

  it('sin una marca única apunta a la lista de categorías', () => {
    expect(hrefCanonicalCatalogo(null)).toBe('https://hotclick.lat/categorias')
  })
})
