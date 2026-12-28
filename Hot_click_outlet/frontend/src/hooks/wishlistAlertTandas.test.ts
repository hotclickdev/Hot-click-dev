import { describe, expect, it } from 'vitest'
import { partirEnTandas, debeAnotarRevision, productosRespondidos, clasificarErrorWishlist, revisarPorTandas } from './wishlistAlertTandas'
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

  it('no entra en bucle infinito si el tamaño es 0 o negativo', () => {
    expect(partirEnTandas([1, 2, 3], 0)).toEqual([[1], [2], [3]])
    expect(partirEnTandas([1, 2, 3], -2)).toEqual([[1], [2], [3]])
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
    expect(clasificarErrorWishlist({ response: { status: 404 } })).toBe(true)
    expect(clasificarErrorWishlist({ response: { status: 400 } })).toBe(true)
    expect(clasificarErrorWishlist({ response: { status: 403 } })).toBe(true)
  })

  it('un 5xx, un 429 o un error sin conexión no cuentan como respuesta', () => {
    expect(clasificarErrorWishlist({ response: { status: 500 } })).toBe(false)
    expect(clasificarErrorWishlist({ response: { status: 502 } })).toBe(false)
    expect(clasificarErrorWishlist({ response: { status: 429 } })).toBe(false)
    expect(clasificarErrorWishlist(new Error('fallo de red'))).toBe(false)
    expect(clasificarErrorWishlist('timeout')).toBe(false)
  })
})

describe('revisarPorTandas', () => {
  it('espera cada tanda: nunca hay más de 4 peticiones en vuelo con 30 favoritos', async () => {
    const ids = Array.from({ length: 30 }, (_, i) => i + 1)
    let enVuelo = 0
    let maximoEnVuelo = 0
    const pedir = async (id: number): Promise<ResultadoPeticion> => {
      enVuelo += 1
      maximoEnVuelo = Math.max(maximoEnVuelo, enVuelo)
      await Promise.resolve()
      enVuelo -= 1
      return { id, respondido: true }
    }
    const resultados = await revisarPorTandas(ids, pedir)
    expect(resultados.length).toBe(30)
    expect(maximoEnVuelo).toBeLessThanOrEqual(4)
  })

  it('se detiene entre tandas cuando debeSeguir devuelve falso', async () => {
    const ids = Array.from({ length: 10 }, (_, i) => i + 1)
    let llamadas = 0
    const pedir = async (id: number): Promise<ResultadoPeticion> => {
      llamadas += 1
      return { id, respondido: true }
    }
    const resultados = await revisarPorTandas(ids, pedir, () => llamadas < 4)
    expect(llamadas).toBe(4)
    expect(resultados.length).toBe(4)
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
