import { describe, expect, it, vi } from 'vitest'

type PostMock = (url: string, body?: unknown) => Promise<{ data: Record<string, unknown> }>
const post = vi.hoisted(() => vi.fn<PostMock>(() => Promise.resolve({ data: { destino: 'd', monto: 1 } })))
vi.mock('./api', () => ({ default: { defaults: { baseURL: '' }, post: vi.fn(), get: vi.fn(), delete: vi.fn() } }))
vi.mock('axios', () => ({ default: { create: () => ({ post, get: vi.fn() }) } }))

import { esUrlPagoSegura, posService } from './posService'

describe('posService.iniciarSinpeOnvoQr', () => {
  it('manda identificación, tipo y teléfono del pagador', async () => {
    await posService.iniciarSinpeOnvoQr('tok', '01-0000-0000', 0, '+50600000001')
    expect(post).toHaveBeenCalledWith('/pos/qr/pago/tok/sinpe-onvo', {
      identificacion: '01-0000-0000', tipoIdentificacion: 0, telefono: '+50600000001',
    })
  })
})

describe('esUrlPagoSegura (B3)', () => {
  it('solo acepta https sin credenciales', () => {
    expect(esUrlPagoSegura('https://pay.onvo.example/x')).toBe(true)
    expect(esUrlPagoSegura('http://pay.onvo.example/x')).toBe(false)
    expect(esUrlPagoSegura('javascript:alert(1)')).toBe(false)
    expect(esUrlPagoSegura('https://u:p@pay.onvo.example/x')).toBe(false)
    expect(esUrlPagoSegura('no es url')).toBe(false)
    expect(esUrlPagoSegura(undefined)).toBe(false)
  })
})

describe('posService.iniciarTarjetaOnvoQr', () => {
  it('pide la página de pago de ONVO para el token, sin cuerpo', async () => {
    post.mockResolvedValueOnce({ data: { url: 'https://pay.onvo.example/x', monto: 5000, moneda: 'CRC' } })
    const r = await posService.iniciarTarjetaOnvoQr('tok')
    expect(post).toHaveBeenLastCalledWith('/pos/qr/pago/tok/tarjeta-onvo')
    expect(r.url).toBe('https://pay.onvo.example/x')
  })
})
