import { describe, it, expect, vi, afterEach } from 'vitest'
import {
  cargarCatalogoCompleto,
  CATALOGO_LOTE,
  ESPERA_REINTENTO_MS,
  MAX_REINTENTOS_LOTE,
} from './useCatalogoFetch'

const pagina = (page: number, size: number, total: number) => ({
  data: {
    totalElements: total,
    content: Array.from({ length: Math.max(0, Math.min(size, total - page * size)) }, (_, i) => ({ id: page * size + i })),
  },
})

/** Un rechazo como los de axios: la red cae sin `response`; el servidor contesta con un estado. */
const falloCon = (origen: number | 'red') => (
  origen === 'red'
    ? new Error('red')
    : Object.assign(new Error(String(origen)), { response: { status: origen } })
)

afterEach(() => { vi.useRealTimers() })

describe('cargarCatalogoCompleto: reintentos del lote que falla', () => {
  it('un lote que falla una vez se reintenta con espera corta y se ven todos los productos', async () => {
    vi.useFakeTimers()
    const momentosPorLote = new Map<number, number[]>()
    const getPage = vi.fn(async (p: number, s: number) => {
      const momentos = momentosPorLote.get(p) ?? []
      momentos.push(Date.now())
      momentosPorLote.set(p, momentos)
      if (p === 2 && momentos.length === 1) throw falloCon(503)
      return pagina(p, s, 155)
    })
    const promesa = cargarCatalogoCompleto(getPage)
    await vi.runAllTimersAsync()
    await expect(promesa).resolves.toHaveLength(155)
    expect(getPage.mock.calls.filter(([p]) => p === 2)).toHaveLength(2)
    const momentos = momentosPorLote.get(2) ?? []
    expect(momentos[1] - momentos[0]).toBeGreaterThanOrEqual(ESPERA_REINTENTO_MS)
    expect(getPage.mock.calls.every(([, s]) => s === CATALOGO_LOTE)).toBe(true)
  })

  it.each(['red', 429, 502, 503, 504] as const)('reintenta %s una vez y el catálogo completo aparece', async (fallo) => {
    vi.useFakeTimers()
    let primerIntento = true
    const getPage = vi.fn(async (p: number, s: number) => {
      if (p === 1 && primerIntento) {
        primerIntento = false
        throw falloCon(fallo)
      }
      return pagina(p, s, 60)
    })
    const promesa = cargarCatalogoCompleto(getPage)
    await vi.runAllTimersAsync()
    await expect(promesa).resolves.toHaveLength(60)
    expect(getPage.mock.calls.filter(([p]) => p === 1)).toHaveLength(2)
  })

  it('un 404 no se reintenta: falla de inmediato, como hoy', async () => {
    const getPage = vi.fn((p: number, s: number) => (
      p === 1 ? Promise.reject(falloCon(404)) : Promise.resolve(pagina(p, s, 120))
    ))
    await expect(cargarCatalogoCompleto(getPage)).rejects.toThrow('404')
    expect(getPage).toHaveBeenCalledTimes(3)
  })

  it('si el lote sigue fallando tras dos reintentos, la carga falla entera', async () => {
    vi.useFakeTimers()
    const getPage = vi.fn((p: number, s: number) => (
      p === 1 ? Promise.reject(falloCon(503)) : Promise.resolve(pagina(p, s, 155))
    ))
    const promesa = cargarCatalogoCompleto(getPage)
    const rechazo = expect(promesa).rejects.toThrow('503')
    await vi.runAllTimersAsync()
    await rechazo
    expect(getPage.mock.calls.filter(([p]) => p === 1)).toHaveLength(1 + MAX_REINTENTOS_LOTE)
  })

  it('si un lote sigue fallando, los demás trabajadores dejan de pedir lotes nuevos', async () => {
    vi.useFakeTimers()
    const lentos = new Set([2, 3, 4])
    const pedidas: number[] = []
    const getPage = vi.fn(async (p: number, s: number) => {
      pedidas.push(p)
      if (p === 1) throw falloCon(503)
      if (lentos.has(p)) await new Promise((resolve) => setTimeout(resolve, 5000))
      return pagina(p, s, 501)
    })
    const promesa = cargarCatalogoCompleto(getPage)
    const rechazo = expect(promesa).rejects.toThrow('503')
    await vi.runAllTimersAsync()
    await rechazo
    expect(pedidas.filter((p) => p >= 5)).toEqual([])
    expect(getPage.mock.calls.filter(([p]) => p === 1)).toHaveLength(1 + MAX_REINTENTOS_LOTE)
  })

  it('un producto repetido entre lotes gana el primero y los que no tienen id se quedan', async () => {
    const primero = { id: 9, version: 'primero' }
    const getPage = vi.fn((p: number) => Promise.resolve(
      p === 0
        ? { data: { totalElements: 55, content: [primero, { sinId: true }, { id: 7 }] } }
        : { data: { totalElements: 55, content: [{ id: 7 }, { id: 9, version: 'repetido' }] } },
    ))
    const todos = await cargarCatalogoCompleto(getPage)
    expect(todos).toHaveLength(3)
    expect(todos[0]).toBe(primero)
    expect(todos[1]).toEqual({ sinId: true })
    expect(todos[2]).toEqual({ id: 7 })
  })
})
