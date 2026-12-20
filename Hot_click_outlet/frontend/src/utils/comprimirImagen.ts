/**
 * Conversión y reducción de fotos en el navegador antes de subirlas. Una foto de celular (4000 px, 3-8 MB) se
 * achica a 1600 px de lado largo y se codifica en WebP (calidad 0,8), que pesa bastante menos que el JPEG
 * equivalente y conserva la transparencia de un logo PNG. Junto a la imagen grande se genera una MINIATURA WebP
 * (480 px, calidad 0,75) para tarjetas y listados.
 *
 * Si el navegador no sabe codificar WebP (`canvas.toBlob` devuelve otro tipo) se cae a lo de siempre: JPEG, o PNG
 * si era PNG. Si algo falla (navegador viejo, formato que no decodifica) se sube el archivo original y decide el
 * backend, que re-codifica JPG/PNG y acepta WebP (ver `StorageImageValidator`).
 */

/** Tope del backend (`StorageImageValidator`) y de todos los selectores de foto. */
export const MAX_BYTES_IMAGEN = 10 * 1024 * 1024
export const MAX_LADO_SUBIDA = 1600
export const CALIDAD_WEBP = 0.8
/** Calidad del respaldo JPEG (navegadores sin WebP en canvas). */
export const CALIDAD_SUBIDA = 0.85
export const MAX_LADO_MINIATURA = 480
export const CALIDAD_MINIATURA = 0.75

const TIPO_WEBP = 'image/webp'

/** Medidas finales manteniendo la proporción; nunca agranda. */
export function dimensionesDestino(ancho: number, alto: number, maxLado = MAX_LADO_SUBIDA): { ancho: number; alto: number } {
  const lado = Math.max(ancho, alto)
  if (lado <= maxLado || lado <= 0) return { ancho, alto }
  const escala = maxLado / lado
  return { ancho: Math.max(1, Math.round(ancho * escala)), alto: Math.max(1, Math.round(alto * escala)) }
}

/**
 * SVG no se toca. GIF sí: el backend ya se queda con el primer cuadro (nunca guarda animaciones), así que
 * convertirlo en el navegador da el mismo resultado y pesa mucho menos.
 */
export function convieneComprimir(file: Pick<File, 'type' | 'size'>): boolean {
  if (!file.type.startsWith('image/')) return false
  if (file.type === 'image/svg+xml') return false
  return true
}

function aBlob(canvas: HTMLCanvasElement, tipo: string, calidad: number): Promise<Blob | null> {
  return new Promise((resolve) => canvas.toBlob(resolve, tipo, calidad))
}

let soporteWebp: Promise<boolean> | null = null

/**
 * True si este navegador codifica WebP en un canvas (Chrome, Firefox, Edge, Safari 17+). Se prueba de verdad:
 * los navegadores sin soporte ignoran el tipo pedido y devuelven PNG. El resultado se guarda.
 */
export function soportaWebp(): Promise<boolean> {
  if (!soporteWebp) {
    soporteWebp = (async () => {
      try {
        if (typeof document === 'undefined') return false
        const canvas = document.createElement('canvas')
        canvas.width = 1
        canvas.height = 1
        const blob = await aBlob(canvas, TIPO_WEBP, CALIDAD_WEBP)
        return blob?.type === TIPO_WEBP
      } catch {
        return false
      }
    })()
  }
  return soporteWebp
}

/** Solo para pruebas: olvida el soporte detectado. */
export function reiniciarDeteccionWebp(): void {
  soporteWebp = null
}

function nombreCon(nombre: string, extension: string): string {
  const base = nombre.replace(/\.[^.]+$/, '') || 'foto'
  return `${base}.${extension}`
}

export type FotoParaSubir = {
  archivo: File
  /** Miniatura WebP (480 px) o `null` si no se pudo generar o la foto grande no es WebP. */
  miniatura: File | null
}

type Opciones = { maxLado?: number; calidad?: number }

function dibujar(bitmap: ImageBitmap, ancho: number, alto: number, fondoBlanco: boolean): HTMLCanvasElement | null {
  const canvas = document.createElement('canvas')
  canvas.width = ancho
  canvas.height = alto
  const ctx = canvas.getContext('2d')
  if (!ctx) return null
  if (fondoBlanco) {
    // JPEG no tiene transparencia: fondo blanco en vez de negro para PNG/WebP/GIF con alfa.
    ctx.fillStyle = '#ffffff'
    ctx.fillRect(0, 0, ancho, alto)
  }
  ctx.imageSmoothingQuality = 'high'
  ctx.drawImage(bitmap, 0, 0, ancho, alto)
  return canvas
}

async function generarMiniatura(bitmap: ImageBitmap, nombre: string, lastModified: number): Promise<File | null> {
  try {
    const dim = dimensionesDestino(bitmap.width, bitmap.height, MAX_LADO_MINIATURA)
    const canvas = dibujar(bitmap, dim.ancho, dim.alto, false)
    if (!canvas) return null
    const blob = await aBlob(canvas, TIPO_WEBP, CALIDAD_MINIATURA)
    if (!blob || blob.size === 0 || blob.type !== TIPO_WEBP) return null
    return new File([blob], nombreCon(nombre, 'webp'), { type: TIPO_WEBP, lastModified })
  } catch {
    return null
  }
}

async function procesar(file: File, { maxLado = MAX_LADO_SUBIDA, calidad }: Opciones, conMiniatura: boolean): Promise<FotoParaSubir> {
  const sinCambios: FotoParaSubir = { archivo: file, miniatura: null }
  if (!convieneComprimir(file)) return sinCambios
  if (typeof createImageBitmap !== 'function' || typeof document === 'undefined') return sinCambios

  let bitmap: ImageBitmap | null = null
  try {
    // from-image: aplica la orientación EXIF (fotos de celular giradas) antes de dibujar.
    bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' })
    const destino = dimensionesDestino(bitmap.width, bitmap.height, maxLado)
    const achica = destino.ancho !== bitmap.width || destino.alto !== bitmap.height
    const webp = await soportaWebp()
    const esPng = file.type === 'image/png'

    // WebP conserva el alfa; solo el respaldo JPEG necesita fondo blanco.
    const tipo = webp ? TIPO_WEBP : esPng ? 'image/png' : 'image/jpeg'
    const canvas = dibujar(bitmap, destino.ancho, destino.alto, tipo === 'image/jpeg')
    if (!canvas) return sinCambios
    const blob = await aBlob(canvas, tipo, calidad ?? (webp ? CALIDAD_WEBP : CALIDAD_SUBIDA))
    if (!blob || blob.size === 0) return sinCambios

    // Si el navegador devolvió otro tipo del pedido (sin soporte real), el archivo se rotula con el tipo real.
    const tipoReal = blob.type || tipo
    // Sin achicar, si el resultado no pesa menos se queda la original (cada recompresión pierde calidad).
    const conservaOriginal = !achica && blob.size >= file.size
    const archivo = conservaOriginal
      ? file
      : new File([blob], nombreCon(file.name, tipoReal === TIPO_WEBP ? 'webp' : tipoReal === 'image/png' ? 'png' : 'jpg'), {
          type: tipoReal,
          lastModified: file.lastModified,
        })

    // La miniatura se nombra por convención a partir de la clave de la foto grande, que solo vale si es WebP.
    const miniatura = conMiniatura && archivo.type === TIPO_WEBP
      ? await generarMiniatura(bitmap, file.name, file.lastModified)
      : null
    return { archivo, miniatura }
  } catch {
    return sinCambios
  } finally {
    bitmap?.close()
  }
}

/**
 * Devuelve la foto achicada en WebP (o JPEG/PNG en navegadores sin WebP) o el mismo archivo si no hace falta o no
 * se puede. Nunca rechaza.
 */
export async function comprimirParaSubir(file: File, opciones: Opciones = {}): Promise<File> {
  return (await procesar(file, opciones, false)).archivo
}

/** Igual que {@link comprimirParaSubir} y además la miniatura WebP (solo si la foto grande salió en WebP). */
export async function comprimirConMiniatura(file: File, opciones: Opciones = {}): Promise<FotoParaSubir> {
  return procesar(file, opciones, true)
}
