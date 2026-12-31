import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { configClaveCompra, olvidarClaveCompra } from './claveCompra'
import type { CheckoutPayload } from '@/types/pedido'

const compra = (cantidad: number, extra: Record<string, unknown> = {}) =>
  ({ provider: 'ONVO', items: [{ productoId: 1, cantidad }], ...extra }) as unknown as CheckoutPayload

const clave = (p: CheckoutPayload) => configClaveCompra(p).headers['X-Idempotency-Key']

describe('clave por intento de compra', () => {
  beforeEach(() => {
    const datos = new Map<string, string>()
    vi.stubGlobal('sessionStorage', {
      getItem: (k: string) => datos.get(k) ?? null,
      setItem: (k: string, v: string) => void datos.set(k, v),
      removeItem: (k: string) => void datos.delete(k),
    })
  })

  afterEach(() => vi.unstubAllGlobals())

  it('la misma compra repite la clave aunque cambien el QR o la atribución', () => {
    const primera = clave(compra(1, { posQrToken: 'qr' }))
    expect(clave(compra(1))).toBe(primera)
    expect(clave(compra(1, { atribucion: { fbp: 'x' } }))).toBe(primera)
  })

  it('si la compra cambia, cambia la clave', () => {
    const primera = clave(compra(1))
    expect(clave(compra(2))).not.toBe(primera)
  })

  it('después de olvidarla, la misma compra lleva otra clave', () => {
    const primera = clave(compra(1))
    olvidarClaveCompra()
    expect(clave(compra(1))).not.toBe(primera)
  })
})
