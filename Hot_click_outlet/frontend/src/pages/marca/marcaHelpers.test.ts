import { describe, expect, it } from 'vitest'
import type { Producto } from '@/types/producto'
import { idMarcaCanonico, inicialesMarca, marcaPorId, rutaMarca, tiendasDeMarca } from './marcaHelpers'

describe('marcaHelpers', () => {
  it('rutaMarca arma /marca/:id', () => {
    expect(rutaMarca(12)).toBe('/marca/12')
    expect(rutaMarca('7')).toBe('/marca/7')
  })

  it('marcaPorId busca entre las públicas por id numérico o texto', () => {
    const marcas = [{ id: 3, nombreMarca: 'Acme' }, { id: 8, nombreMarca: 'Zeta' }]
    expect(marcaPorId(marcas, '8')?.nombreMarca).toBe('Zeta')
    expect(marcaPorId(marcas, '99')).toBeNull()
    expect(marcaPorId([], '3')).toBeNull()
  })

  it('inicialesMarca usa hasta dos letras', () => {
    expect(inicialesMarca('acme')).toBe('A')
    expect(inicialesMarca('  Casa   Luna 506 ')).toBe('CL')
    expect(inicialesMarca('')).toBe('')
  })

  it('tiendasDeMarca cuenta productos por tienda y descarta los sin tienda', () => {
    const p = (id: number, slug: string | null, nombre: string | null) => ({ id, empresaSlug: slug, empresaNombre: nombre }) as unknown as Producto
    expect(tiendasDeMarca([p(1, 'b', 'Beta'), p(2, 'a', 'Alfa'), p(3, 'b', 'Beta'), p(4, null, null)])).toEqual([
      { slug: 'b', nombre: 'Beta', productos: 2 },
      { slug: 'a', nombre: 'Alfa', productos: 1 },
    ])
  })
})

describe('idMarcaCanonico', () => {
  it('normaliza ceros a la izquierda y rechaza lo no numérico, el cero y lo enorme', () => {
    expect(idMarcaCanonico('0012')).toBe('12')
    expect(idMarcaCanonico('12')).toBe('12')
    for (const malo of ['', 'abc', '0', '-3', '1e3', '99999999999999999999']) expect(idMarcaCanonico(malo)).toBeNull()
  })
})
