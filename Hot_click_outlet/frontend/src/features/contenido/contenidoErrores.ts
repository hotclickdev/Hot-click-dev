/** Traduce el error de axios de las subidas y del guardado a una categoría que la pantalla sabe mostrar. */

export type CategoriaError =
  | 'RECHAZO' // foto o video rechazado por el filtro: se muestra el mensaje del servidor tal cual
  | 'CUPO_VIDEOS' // 403
  | 'GRANDE' // 413
  | 'VIDEO_NO_DISPONIBLE' // 503: sugerir pegar un enlace
  | 'DEMASIADAS_SUBIDAS' // 429: límite de subidas seguidas
  | 'CONTENIDO_CAMBIO' // 409 (admin): el vendedor cambió el contenido mientras se revisaba
  | 'INVALIDO' // 400 con mensaje
  | 'OTRO'

export interface ErrorContenido {
  categoria: CategoriaError
  /** Mensaje del backend, si vino uno. */
  mensaje: string | null
  /** TEXTO_SUPERPUESTO, MENORES, CONTENIDO_NO_PERMITIDO, VIDEO_NO_DISPONIBLE... */
  codigo: string | null
}

type Cuerpo = { message?: unknown; codigo?: unknown; data?: { codigo?: unknown; rechazado?: unknown } | null }

function texto(valor: unknown): string | null {
  return typeof valor === 'string' && valor.trim() !== '' ? valor : null
}

export function clasificarErrorContenido(err: unknown): ErrorContenido {
  const resp = (err as { response?: { status?: number; data?: unknown } } | null)?.response
  const status = resp?.status
  const cuerpo = (resp?.data && typeof resp.data === 'object' ? resp.data : {}) as Cuerpo
  const mensaje = texto(cuerpo.message)
  const codigo = texto(cuerpo.data?.codigo) ?? texto(cuerpo.codigo)

  if (status === 429) return { categoria: 'DEMASIADAS_SUBIDAS', mensaje: null, codigo } // texto propio, no el del servidor
  if (status === 409 && codigo === 'CONTENIDO_CAMBIO') return { categoria: 'CONTENIDO_CAMBIO', mensaje, codigo }
  if (status === 413) return { categoria: 'GRANDE', mensaje, codigo }
  if (status === 503 && codigo === 'VIDEO_NO_DISPONIBLE') return { categoria: 'VIDEO_NO_DISPONIBLE', mensaje, codigo }
  if (status === 403) return { categoria: 'CUPO_VIDEOS', mensaje, codigo }
  if (status === 400 && (cuerpo.data?.rechazado === true || codigo !== null)) {
    return { categoria: 'RECHAZO', mensaje, codigo }
  }
  if (status === 400 && mensaje) return { categoria: 'INVALIDO', mensaje, codigo }
  return { categoria: 'OTRO', mensaje, codigo }
}

/** Clave i18n (bajo `contenido.errores`) para las categorías sin texto propio del servidor. */
export function claveErrorContenido(e: ErrorContenido): string {
  switch (e.categoria) {
    case 'CUPO_VIDEOS': return 'cupoVideos'
    case 'GRANDE': return 'grande'
    case 'VIDEO_NO_DISPONIBLE': return 'videoNoDisponible'
    case 'DEMASIADAS_SUBIDAS': return 'demasiadasSubidas'
    default: return 'generico'
  }
}
