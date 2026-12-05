import { streamChat } from '@/components/ai/aiChat/aiChatStream'
import type { AiChatMensaje } from '@/components/ai/aiChat/aiChatHelpers'

export type FaseAsesor = 'inactivo' | 'buscando' | 'respondiendo' | 'respondido' | 'error'

export type EstadoAsesor = {
  fase: FaseAsesor
  pregunta: string
  texto: string
}

export const ESTADO_ASESOR_INICIAL: EstadoAsesor = { fase: 'inactivo', pregunta: '', texto: '' }

function estadoDesde(pregunta: string, mensajes: AiChatMensaje[]): EstadoAsesor {
  const ultimo = mensajes[mensajes.length - 1]
  if (!ultimo) return { fase: 'buscando', pregunta, texto: '' }
  if (ultimo.failed) return { fase: 'error', pregunta, texto: '' }
  if (ultimo.typing) return { fase: ultimo.texto ? 'respondiendo' : 'buscando', pregunta, texto: ultimo.texto ?? '' }
  return { fase: 'respondido', pregunta, texto: ultimo.texto ?? '' }
}

/**
 * Pregunta al asesor de la ficha (`POST /api/public/chat` con `productoId`) y avisa cada cambio de estado.
 * La respuesta es texto plano para mostrar en la misma página; no abre el chat ni ninguna ventana.
 */
export async function consultarAsesorProducto(args: {
  empresaSlug: string
  productoId: string | number
  pregunta: string
  alCambiar: (estado: EstadoAsesor) => void
}): Promise<EstadoAsesor> {
  const { empresaSlug, productoId, alCambiar } = args
  const pregunta = args.pregunta.trim()
  let mensajes: AiChatMensaje[] = [
    { rol: 'user', texto: pregunta },
    { rol: 'assistant', typing: true, texto: '', productos: [] },
  ]
  let estado = estadoDesde(pregunta, mensajes)
  alCambiar(estado)
  const setMensajes = (cambio: AiChatMensaje[] | ((previos: AiChatMensaje[]) => AiChatMensaje[])) => {
    mensajes = typeof cambio === 'function' ? cambio(mensajes) : cambio
    estado = estadoDesde(pregunta, mensajes)
    alCambiar(estado)
  }
  await streamChat({
    empresaSlug, msg: pregunta, history: [], context: 'GENERAL', focusIds: [productoId], productoId, setMensajes,
  })
  // Si el flujo terminó sin evento final, el último mensaje sigue «escribiendo»: se trata como error.
  if (estado.fase === 'buscando' || estado.fase === 'respondiendo') {
    estado = { fase: estado.texto ? 'respondido' : 'error', pregunta, texto: estado.texto }
    alCambiar(estado)
  }
  return estado
}
