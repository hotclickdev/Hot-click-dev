import { describe, expect, it, vi } from 'vitest'
import { entregarFotoSubida } from './entregarFotoSubida'

const foto = new File([new Uint8Array([1])], 'f.jpg', { type: 'image/jpeg' })

describe('entregarFotoSubida', () => {
  it('entrega el archivo solo tras recibir la URL', async () => {
    const orden: string[] = []
    const r = await entregarFotoSubida(foto, async () => 'https://x/f.jpg', {
      onImagenChange: () => orden.push('imagen'),
      onArchivoElegido: () => orden.push('archivo'),
    })
    expect(r).toBe('ok')
    expect(orden).toEqual(['imagen', 'archivo'])
  })

  it('no entrega el archivo si no hay URL, se omite o la subida falla', async () => {
    const onArchivoElegido = vi.fn()
    const onImagenChange = vi.fn()
    expect(await entregarFotoSubida(foto, async () => '', { onImagenChange, onArchivoElegido })).toBe('sin-url')
    expect(await entregarFotoSubida(foto, async () => null, { onImagenChange, onArchivoElegido })).toBe('omitida')
    await expect(
      entregarFotoSubida(foto, async () => { throw new Error('boom') }, { onImagenChange, onArchivoElegido }),
    ).rejects.toThrow('boom')
    expect(onArchivoElegido).not.toHaveBeenCalled()
    expect(onImagenChange).not.toHaveBeenCalled()
  })
})
