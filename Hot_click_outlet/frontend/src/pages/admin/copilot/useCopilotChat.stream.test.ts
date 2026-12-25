import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { streamCopilot } from './useCopilotChat'

function respuesta(partes: string[], cortarAlFinal: boolean) {
  const enc = new TextEncoder()
  let i = 0
  const body = new ReadableStream<Uint8Array>({
    pull(c) {
      if (i < partes.length) c.enqueue(enc.encode(partes[i++]))
      else if (cortarAlFinal) c.error(new TypeError('network error'))
      else c.close()
    },
  })
  return new Response(body, { status: 200 })
}

beforeEach(() => vi.stubGlobal('localStorage', { getItem: () => null }))
afterEach(() => vi.unstubAllGlobals())

describe('streamCopilot', () => {
  it('un corte de conexión posterior a done conserva la respuesta', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(respuesta(['data: {"text":"Hola dueño"}\n\n', 'event: done\ndata: {}\n\n'], true)))
    const r = await streamCopilot('hola', () => {}, () => {})
    expect(r.text).toBe('Hola dueño')
    expect(r.error).toBe('')
  })
  it('un corte sin done sigue siendo error', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(respuesta(['data: {"text":"a"}\n\n'], true)))
    await expect(streamCopilot('hola', () => {}, () => {})).rejects.toThrow()
  })
  it('muestra el error de validación del servidor', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({ message: 'Mensaje demasiado largo' }), { status: 400 })))
    const r = await streamCopilot('x', () => {}, () => {})
    expect(r.error).toBe('Mensaje demasiado largo')
  })
})
