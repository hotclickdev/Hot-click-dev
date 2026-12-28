import { describe, expect, it } from 'vitest'
import { partirEnTandas, debeAnotarRevision, productosRespondidos } from './wishlistAlertTandas'
import type { ResultadoPeticion } from './wishlistAlertTandas'

const resultado = (id: number, extra: Partial<ResultadoPeticion> = {}): ResultadoPeticion =>
  ({ id, respondido: true, ...extra }) as ResultadoPeticion

describe('partirEnTandas', () => {
  it('no lanza más de 4 peticiones a la vez con 30 favoritos', () => {
    const ids = Array.from({ length: 30 }, (_, i) => i + 1)
    const tandas = partirEnTandas(ids)
    expect(tandas.length).toBe(8)
    for (const tanda of tandas) expect(tanda.length).toBeLessThanOrEqual(4)
    expect(tandas.flat()).toEqual(ids)
  })

  it('soporta listas menores al tamaño de tanda y listas vacías', () => {
    expect(partirEnTandas([1, 2, 3])).toEqual([[1, 2, 3]])
    expect(partirEnTandas([])).toEqual([])
  })
})

describe('debeAnotarRevision', () => {
  it('anota si al menos una petición recibió respuesta', () => {
    expect(debeAnotarRevision([
      resultado(1, { respondido: false }),
      resultado(2, { respondido: true }),
    ])).toBe(true)
  })

  it('no anota cuando todo falló sin conexión', () => {
    expect(debeAnotarRevision([
      resultado(1, { respondido: false }),
      resultado(2, { respondido: false }),
    ])).toBe(false)
  })

  it('un 404 cuenta como respuesta: el producto ya no existe', () => {
    expect(debeAnotarRevision([resultado(1, { respondido: true })])).toBe(true)
  })
})

describe('productosRespondidos', () => {
  it('devuelve solo los productos que llegaron con datos', () => {
    const p = { id: 2, nombre: 'Mesa', precio: 5000, stock: 2 } as never
    expect(productosRespondidos([
      resultado(1, { respondido: false }),
      resultado(2, { producto: p }),
      resultado(3, { respondido: true }),
    ])).toEqual([p])
  })
})
