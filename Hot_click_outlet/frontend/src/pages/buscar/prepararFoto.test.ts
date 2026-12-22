import { beforeEach, describe, expect, it, vi } from 'vitest'
import { comprimirParaSubir } from '@/utils/comprimirImagen'
import { FOTO_MAX_BYTES } from './busquedaFoto'
import { esHeic, prepararFoto } from './prepararFoto'

vi.mock('@/utils/comprimirImagen', () => ({ comprimirParaSubir: vi.fn() }))

const comprimir = vi.mocked(comprimirParaSubir)
const foto = (nombre: string, type: string, bytes: number) => new File([new Uint8Array(bytes)], nombre, { type })
const webp = foto('foto.webp', 'image/webp', 1000)

describe('prepararFoto', () => {
  beforeEach(() => comprimir.mockReset())

  it('deja igual una foto compatible de hasta 5 MB', async () => {
    const original = foto('a.jpg', 'image/jpeg', FOTO_MAX_BYTES)
    expect(await prepararFoto(original)).toEqual({ archivo: original, validacion: 'ok' })
    expect(comprimir).not.toHaveBeenCalled()
  })

  it('reduce una foto de más de 5 MB antes de subirla', async () => {
    comprimir.mockResolvedValue(webp)
    const r = await prepararFoto(foto('a.jpg', 'image/jpeg', FOTO_MAX_BYTES + 1))
    expect(r).toEqual({ archivo: webp, validacion: 'ok' })
  })

  it('si no se pudo reducir, avisa que pesa mucho', async () => {
    comprimir.mockImplementation(async (f) => f)
    expect((await prepararFoto(foto('a.jpg', 'image/jpeg', FOTO_MAX_BYTES + 1))).validacion).toBe('pesada')
  })

  it('convierte HEIC si el navegador puede, también cuando llega sin tipo', async () => {
    comprimir.mockResolvedValue(webp)
    expect(await prepararFoto(foto('IMG.HEIC', '', 100))).toEqual({ archivo: webp, validacion: 'ok' })
    expect(comprimir.mock.calls[0][0].type).toBe('image/heic')
    expect((await prepararFoto(foto('a.heif', 'image/heif', 100))).validacion).toBe('ok')
  })

  it('si el navegador no abre HEIC lo dice, sin confundirlo con otro formato', async () => {
    comprimir.mockImplementation(async (f) => f)
    expect((await prepararFoto(foto('a.heic', 'image/heic', 100))).validacion).toBe('heic')
    expect((await prepararFoto(foto('a.heic', '', FOTO_MAX_BYTES + 1))).validacion).toBe('heic')
  })

  it('no toca archivos vacíos ni de otro formato', async () => {
    expect((await prepararFoto(foto('a.heic', 'image/heic', 0))).validacion).toBe('vacia')
    expect((await prepararFoto(foto('a.pdf', 'application/pdf', FOTO_MAX_BYTES + 1))).validacion).toBe('formato')
    expect(comprimir).not.toHaveBeenCalled()
  })
})

describe('esHeic', () => {
  it('manda el tipo; la extensión solo cuenta si no hay tipo', () => {
    expect(esHeic({ type: 'image/heic', name: 'x' })).toBe(true)
    expect(esHeic({ type: '', name: 'x.heic' })).toBe(true)
    expect(esHeic({ type: 'image/jpeg', name: 'x.heic' })).toBe(false)
  })
})
