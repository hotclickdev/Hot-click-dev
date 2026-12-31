import type { VideoDetectado } from './productoHelpers'

/**
 * Identidad del video del reproductor: `embedUrl` + `url`. La misma tarjeta reutilizada (historias de la
 * tienda, «Visto en redes») la usa como llave para volver a la portada al cambiar de video. El título y la
 * portada no cuentan: el mismo video con otro título no se reinicia.
 */
export function identidadVideo(video: Pick<VideoDetectado, 'embedUrl' | 'url'>): string {
  return `${video.embedUrl ?? ''}\n${video.url}`
}

/**
 * Qué imagen muestra la portada de la tarjeta: la miniatura de la red y, si falla, la foto del producto;
 * si ambas fallan (o no hay ninguna), sin imagen para que quede el fondo gris con el botón. `fallos` son
 * las portadas que ya se intentaron y no cargaron; al cambiar de video arranca de nuevo en cero.
 */
export function portadaAMostrar(
  video: Pick<VideoDetectado, 'miniatura'>,
  portada: string | null | undefined,
  fallos: number,
): { imagen: string | null; esMiniatura: boolean } {
  const candidatas = [...new Set([video.miniatura, portada ?? null].filter((x): x is string => x !== null && x !== ''))]
  const imagen = fallos >= 0 && fallos < candidatas.length ? candidatas[fallos] : null
  return { imagen, esMiniatura: imagen !== null && imagen === video.miniatura }
}
