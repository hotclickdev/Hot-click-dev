import { afterEach, describe, expect, it, vi } from 'vitest'
import { consultarAsesorProducto, type EstadoAsesor } from './asesorProducto'

vi.mock('@/utils/visitorId', () => ({ getOrCreateVisitorId: () => '0b5f2c1e-3f0a-4d0e-9a52-1d6f0c9a7b11' }))

function sse(texto: string, status = 200) {
  const bytes = new TextEncoder().encode(texto)
  return new Response(new ReadableStream({ start(c) { c.enqueue(bytes); c.close() } }), { status })
}

async function correr(respuesta: Response | Error) {
  const fetchMock = respuesta instanceof Error ? vi.fn().mockRejectedValue(respuesta) : vi.fn().mockResolvedValue(respuesta)
  vi.stubGlobal('fetch', fetchMock)
  const estados: EstadoAsesor[] = []
  const final = await consultarAsesorProducto({
    empresaSlug: 'hotclick', productoId: 42, pregunta: ' ¿Qué medidas tiene? ', alCambiar: (e) => estados.push(e),
  })
  return { fetchMock, estados, final }
}

describe('asesor de la ficha (API simulada, sin llamadas reales)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('manda productoId y la pregunta a /api/public/chat', async () => {
    const { fetchMock } = await correr(sse('event: done\ndata: {"opts":[]}\n\n'))
    expect(fetchMock.mock.calls[0][0]).toBe('/api/public/chat?slug=hotclick')
    const body = JSON.parse(fetchMock.mock.calls[0][1].body as string)
    expect(body.productoId).toBe(42)
    expect(body.message).toBe('¿Qué medidas tiene?')
  })

  it('pasa de «buscando» a la respuesta en la misma página', async () => {
    const { estados, final } = await correr(sse(
      'event: delta\ndata: {"text":"Mide 10 cm."}\n\nevent: done\ndata: {"opts":[]}\n\n',
    ))
    expect(estados[0].fase).toBe('buscando')
    expect(final).toEqual({ fase: 'respondido', pregunta: '¿Qué medidas tiene?', texto: 'Mide 10 cm.' })
  })

  it('un error del servidor termina en estado de error, sin texto', async () => {
    const { final } = await correr(sse('event: error\ndata: {"error":"boom"}\n\n'))
    expect(final.fase).toBe('error')
    expect(final.texto).toBe('')
  })

  it('si falla la conexión también termina en error', async () => {
    const consola = vi.spyOn(console, 'error').mockImplementation(() => undefined)
    const { final } = await correr(new Error('red caída'))
    consola.mockRestore()
    expect(final.fase).toBe('error')
  })

  it('un flujo que se corta sin evento final no se queda buscando para siempre', async () => {
    const { final } = await correr(sse(''))
    expect(final.fase).toBe('error')
  })
})
