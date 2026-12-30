import { afterEach, describe, expect, it, vi } from 'vitest'
import type { AiChatMensaje } from './aiChatHelpers'
import { streamChat } from './aiChatStream'

vi.mock('@/utils/visitorId', () => ({ getOrCreateVisitorId: () => '0b5f2c1e-3f0a-4d0e-9a52-1d6f0c9a7b11' }))

function sse(texto: string, cerrar = true) {
  const bytes = new TextEncoder().encode(texto)
  return new Response(new ReadableStream({
    async start(c) {
      if (bytes.length) c.enqueue(bytes)
      await new Promise(r => setTimeout(r, 0))
      if (cerrar) c.close()
      else c.error(new Error('red caída'))
    },
  }), { status: 200 })
}

async function correr(respuesta: Response, envoltura?: (mensajes: AiChatMensaje[]) => AiChatMensaje[]) {
  const fetchMock = vi.fn().mockResolvedValue(respuesta)
  vi.stubGlobal('fetch', fetchMock)
  let mensajes: AiChatMensaje[] = [{ rol: 'user', texto: 'hola' }, { rol: 'assistant', typing: true, texto: '' }]
  let limpiado = false
  const setMensajes = (fn: AiChatMensaje[] | ((p: AiChatMensaje[]) => AiChatMensaje[])) => {
    mensajes = typeof fn === 'function' ? fn(mensajes) : fn
    if (envoltura && !limpiado) {
      limpiado = true
      mensajes = envoltura(mensajes)
    }
  }
  await streamChat({ empresaSlug: 'casa-luna', msg: 'hola', history: [], context: '', setMensajes })
  return { fetchMock, mensajes }
}

describe('streamChat: cortes de la respuesta', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('cierra el mensaje con el texto recibido si no llega done', async () => {
    const { mensajes } = await correr(sse('event: delta\ndata: {"text":"parcial"}\n\n'))
    const ultimo = mensajes[mensajes.length - 1]
    expect(ultimo.typing).toBeUndefined()
    expect(ultimo.failed).toBeUndefined()
    expect(ultimo.texto).toBe('parcial')
  })

  it('conserva texto y productos si la red se cae a media respuesta', async () => {
    const cuerpo = 'event: products\ndata: {"productos":[{"nombre":"Mochila","precio_venta":5000}]}\n\n'
      + 'event: delta\ndata: {"text":"parcial"}\n\n'
    const { mensajes } = await correr(sse(cuerpo, false))
    const ultimo = mensajes[mensajes.length - 1]
    expect(ultimo.typing).toBeUndefined()
    expect(ultimo.failed).toBeUndefined()
    expect(ultimo.texto).toBe('parcial')
    expect(ultimo.productos?.[0].nombre).toBe('Mochila')
  })

  it('marca la falla con failedQuery si el corte llegó sin contenido', async () => {
    const { mensajes } = await correr(sse(''))
    const ultimo = mensajes[mensajes.length - 1]
    expect(ultimo.failed).toBe(true)
    expect(ultimo.failedQuery).toBe('hola')
    expect(ultimo.typing).toBeUndefined()
  })

  it('la falla de red sin contenido conserva el texto de conexión', async () => {
    const { mensajes } = await correr(sse('', false))
    const ultimo = mensajes[mensajes.length - 1]
    expect(ultimo.failed).toBe(true)
    expect(ultimo.failedQuery).toBe('hola')
    expect(ultimo.texto).toBe('No pude conectar. Verificá tu conexión.')
  })

  it('un done posterior al error no borra el mensaje de error', async () => {
    const cuerpo = 'event: error\ndata: {"error":"boom"}\n\n' + 'event: done\ndata: {"opts":[]}\n\n'
    const { mensajes } = await correr(sse(cuerpo))
    const ultimo = mensajes[mensajes.length - 1]
    expect(ultimo.failed).toBe(true)
    expect(ultimo.texto).toBe('boom')
  })

  it('un error posterior al done no toca la respuesta final', async () => {
    const cuerpo = 'event: delta\ndata: {"text":"lista"}\n\n'
      + 'event: done\ndata: {"opts":["ver más"]}\n\n'
      + 'event: error\ndata: {"error":"boom"}\n\n'
    const { mensajes } = await correr(sse(cuerpo))
    const ultimo = mensajes[mensajes.length - 1]
    expect(ultimo.failed).toBeUndefined()
    expect(ultimo.texto).toBe('lista')
    expect(ultimo.opts).toEqual(['ver más'])
  })

  it('el error del servidor trae failedQuery para reintentar', async () => {
    const { mensajes } = await correr(sse('event: error\ndata: {"error":"boom"}\n\n'))
    const ultimo = mensajes[mensajes.length - 1]
    expect(ultimo.failed).toBe(true)
    expect(ultimo.failedQuery).toBe('hola')
  })

  it('procesa la última línea aunque no termine en salto', async () => {
    const { mensajes } = await correr(sse('event: delta\ndata: {"text":"final"}'))
    const ultimo = mensajes[mensajes.length - 1]
    expect(ultimo.texto).toBe('final')
    expect(ultimo.typing).toBeUndefined()
  })

  it('reinicia el nombre del evento en cada línea en blanco', async () => {
    const cuerpo = 'event: delta\ndata: {"text":"a"}\n\ndata: {"text":"b"}\n\n'
    const { mensajes } = await correr(sse(cuerpo))
    const ultimo = mensajes[mensajes.length - 1]
    expect(ultimo.texto).toBe('a')
  })

  it('trata un body nulo como falla de conexión', async () => {
    const { mensajes } = await correr(new Response(null, { status: 200 }))
    const ultimo = mensajes[mensajes.length - 1]
    expect(ultimo.failed).toBe(true)
    expect(ultimo.failedQuery).toBe('hola')
    expect(ultimo.texto).toBe('No pude conectar. Verificá tu conexión.')
  })

  it('no agrega nada si la conversación se limpió a mitad del stream', async () => {
    const cuerpo = 'event: delta\ndata: {"text":"a"}\n\n'
      + 'event: delta\ndata: {"text":"b"}\n\n'
      + 'event: done\ndata: {"opts":[]}\n\n'
    const { mensajes } = await correr(sse(cuerpo), prev => (prev.length > 0 ? [] : prev))
    expect(mensajes).toEqual([])
  })
})
