import { esVideoPermitido } from '@/utils/videoPermitido'
import { LIMITES_CONTENIDO, type ContenidoCuerpo, type ContenidoVista, type TipoContenido } from '@/services/contenidoService'

export interface FormularioContenido {
  tipo: TipoContenido | null
  titulo: string
  intro: string
  pasos: string[]
  imagenes: string[]
  /** Enlace pegado (YouTube, Instagram o TikTok). Excluyente con `videoClave`. */
  videoUrl: string
  /** Clave de un video subido. Excluyente con `videoUrl`. */
  videoClave: string
  productoIds: number[]
}

export const FORMULARIO_VACIO: FormularioContenido = {
  tipo: null,
  titulo: '',
  intro: '',
  pasos: [],
  imagenes: [],
  videoUrl: '',
  videoClave: '',
  productoIds: [],
}

/** Cada clave es una clave i18n bajo `contenido.validacion`. */
export type ErroresContenido = Partial<Record<
  'tipo' | 'titulo' | 'intro' | 'pasos' | 'imagenes' | 'video' | 'videoDoble' | 'productos' | 'medios',
  string
>>

/**
 * Valida el formulario. Un borrador solo pide tipo y título; publicar pide además la intro y al menos una foto o un video.
 */
export function validarContenido(f: FormularioContenido, paraPublicar: boolean): ErroresContenido {
  const e: ErroresContenido = {}
  const titulo = f.titulo.trim()
  const intro = f.intro.trim()
  const videoUrl = f.videoUrl.trim()
  if (!f.tipo) e.tipo = 'tipoRequerido'
  if (!titulo) e.titulo = 'tituloRequerido'
  else if (titulo.length > LIMITES_CONTENIDO.titulo) e.titulo = 'tituloLargo'
  if (intro.length > LIMITES_CONTENIDO.intro) e.intro = 'introLarga'
  else if (paraPublicar && !intro) e.intro = 'introRequerida'
  if (f.pasos.length > LIMITES_CONTENIDO.pasos) e.pasos = 'muchosPasos'
  else if (f.pasos.some((p) => p.length > LIMITES_CONTENIDO.paso)) e.pasos = 'pasoLargo'
  if (f.imagenes.length > LIMITES_CONTENIDO.imagenes) e.imagenes = 'muchasFotos'
  if (videoUrl && f.videoClave) e.videoDoble = 'videoDoble'
  else if (videoUrl && !esVideoPermitido(videoUrl)) e.video = 'enlaceNoPermitido'
  if (f.productoIds.length > LIMITES_CONTENIDO.productos) e.productos = 'muchosProductos'
  if (paraPublicar && f.imagenes.length === 0 && !videoUrl && !f.videoClave) e.medios = 'faltanMedios'
  return e
}

export function hayErrores(e: ErroresContenido): boolean {
  return Object.keys(e).length > 0
}

/** Los pasos vacíos no se mandan. */
export function aCuerpo(f: FormularioContenido): ContenidoCuerpo {
  const videoUrl = f.videoUrl.trim()
  return {
    tipo: f.tipo as TipoContenido,
    titulo: f.titulo.trim(),
    intro: f.intro.trim(),
    pasos: f.pasos.map((p) => p.trim()).filter(Boolean),
    imagenes: f.imagenes,
    videoUrl: videoUrl || null,
    videoClave: f.videoClave || null,
    productoIds: f.productoIds,
  }
}

export function aFormulario(c: ContenidoVista): FormularioContenido {
  return {
    tipo: c.tipo,
    titulo: c.titulo,
    intro: c.intro,
    pasos: c.pasos ?? [],
    imagenes: c.imagenes ?? [],
    videoUrl: c.videoUrl ?? '',
    videoClave: c.videoClave ?? '',
    productoIds: c.productoIds ?? [],
  }
}
