import type { Dispatch, SetStateAction } from 'react'
import { getOrCreateVisitorId } from '@/utils/visitorId'
import { normalizeProduct } from './aiChatHelpers'
import type { AiChatAccion, AiChatMensaje, AiChatProducto, AiProductPayload } from './aiChatHelpers'

type ChatSsePayload = {
  productos?: AiProductPayload[]
  text?: string
  opts?: string[]
  error?: string
  limite?: boolean
  acciones?: AiChatAccion[]
}

type StreamState = {
  assembled: string
  productos: AiChatProducto[]
}

type StreamChatArgs = {
  empresaSlug: string
  msg: string
  history: { rol?: string; texto?: string }[]
  context: string
  focusIds?: Array<string | number>
  productoId?: string | number | null
  setMensajes: Dispatch<SetStateAction<AiChatMensaje[]>>
}

function applySseEvent(
  eventName: string,
  parsed: ChatSsePayload,
  assembled: string,
  productos: AiChatProducto[],
  failedQuery: string,
  setMensajes: Dispatch<SetStateAction<AiChatMensaje[]>>,
): StreamState {
  if (eventName === 'products') {
    const nextProductos = (parsed.productos ?? []).map(normalizeProduct)
    setMensajes(prev => {
      const last = prev[prev.length - 1]
      if (!last?.typing) return prev
      return [...prev.slice(0, -1), { ...last, productos: nextProductos }]
    })
    return { assembled, productos: nextProductos }
  }
  if (eventName === 'delta' && parsed.text) {
    const nextAssembled = assembled + parsed.text
    setMensajes(prev => {
      const last = prev[prev.length - 1]
      if (!last?.typing) return prev
      return [...prev.slice(0, -1), { ...last, texto: nextAssembled, productos }]
    })
    return { assembled: nextAssembled, productos }
  }
  if (eventName === 'done') {
    const backendOpts = parsed.opts ?? []
    setMensajes(prev => {
      const last = prev[prev.length - 1]
      if (!last?.typing) return prev
      return [...prev.slice(0, -1), {
        rol: 'assistant', texto: assembled, productos, categorias: [],
        opts: backendOpts,
      }]
    })
    return { assembled, productos }
  }
  if (eventName === 'error' && parsed.limite) {
    // Cupo diario agotado: aviso amable con botones, no es una falla para reintentar.
    setMensajes(prev => {
      const last = prev[prev.length - 1]
      if (!last?.typing) return prev
      return [...prev.slice(0, -1), {
        rol: 'assistant', texto: parsed.error || 'Llegaste al límite de consultas de hoy.',
        productos: [], categorias: [], acciones: parsed.acciones ?? [],
      }]
    })
    return { assembled, productos }
  }
  if (eventName === 'error') {
    setMensajes(prev => {
      const last = prev[prev.length - 1]
      if (!last?.typing) return prev
      return [...prev.slice(0, -1), {
        rol: 'assistant', failed: true, failedQuery, texto: parsed.error || 'Error al buscar productos',
      }]
    })
  }
  return { assembled, productos }
}

/**
 * Streaming SSE del chat — mismo orden de fetch y eventos que el original.
 */
export async function streamChat({ empresaSlug, msg, history, context, focusIds = [], productoId = null, setMensajes }: StreamChatArgs) {
  let assembled = ''
  let productos: AiChatProducto[] = []
  const textoSinConexion = 'No pude conectar. Verificá tu conexión.'
  // Cierra el último mensaje tras un corte: conserva lo recibido o marca la falla.
  const finalizarCorte = (textoError: string) => {
    setMensajes(prev => {
      const last = prev[prev.length - 1]
      if (!last?.typing) return prev
      if (assembled || productos.length) {
        return [...prev.slice(0, -1), { rol: 'assistant', texto: assembled, productos, categorias: [] }]
      }
      return [...prev.slice(0, -1), { rol: 'assistant', failed: true, failedQuery: msg, texto: textoError }]
    })
  }
  try {
    const visitorId = getOrCreateVisitorId()
    const response = await fetch(`/api/public/chat?slug=${encodeURIComponent(empresaSlug)}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        message: msg,
        offset: 0,
        history,
        context,
        focusIds,
        ...(productoId ? { productoId } : {}),
        ...(visitorId ? { visitorId } : {}),
      }),
    })
    if (!response.ok) throw new Error(response.status === 429 ? '429' : 'err')
    if (!response.body) throw new Error('err')

    const reader = response.body.getReader()
    const decoder = new TextDecoder()
    let buffer = ''
    let eventName = ''
    const procesarLinea = (line: string) => {
      if (!line.trim()) {
        eventName = ''
        return
      }
      if (line.startsWith('event:')) {
        eventName = line.slice(6).trim()
        return
      }
      if (!line.startsWith('data:')) return
      const data = line.slice(5).trim()
      if (!data) return
      try {
        const parsed = JSON.parse(data) as ChatSsePayload
        const next = applySseEvent(eventName, parsed, assembled, productos, msg, setMensajes)
        assembled = next.assembled
        productos = next.productos
      } catch (err: unknown) { console.error(err) }
    }

    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })
      const lines = buffer.split('\n')
      buffer = lines.pop() ?? ''

      for (const line of lines) {
        procesarLinea(line)
      }
    }
    buffer += decoder.decode()
    if (buffer) {
      for (const line of buffer.split('\n')) {
        procesarLinea(line)
      }
    }
    finalizarCorte(textoSinConexion)
  } catch (err: unknown) {
    console.error(err)
    finalizarCorte(err instanceof Error && err.message === '429'
      ? 'Muchas consultas seguidas. Esperá un momento.'
      : textoSinConexion)
  }
}
