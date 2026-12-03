/**
 * Reducción de fotos en el navegador antes de subirlas: una foto de celular (4000 px, 3-8 MB)
 * se achica a 2048 px de lado largo y JPEG 0,85. Ahorra datos móviles y tiempo de subida; el
 * backend igual normaliza todo lo que recibe. Si algo falla (navegador viejo, formato que el
 * navegador no decodifica), se sube el archivo original y decide el backend.
 */

/** Tope del backend (`StorageImageValidator`) y de todos los selectores de foto. */
export const MAX_BYTES_IMAGEN = 10 * 1024 * 1024
export const MAX_LADO_SUBIDA = 2048
export const CALIDAD_SUBIDA = 0.85

/** Una foto JPEG chica no se recomprime (cada recompresión pierde calidad). */
const UMBRAL_SIN_TOCAR = 1024 * 1024

/** Medidas finales manteniendo la proporción; nunca agranda. */
export function dimensionesDestino(ancho: number, alto: number, maxLado = MAX_LADO_SUBIDA): { ancho: number; alto: number } {
  const lado = Math.max(ancho, alto)
  if (lado <= maxLado || lado <= 0) return { ancho, alto }
  const escala = maxLado / lado
  return { ancho: Math.max(1, Math.round(ancho * escala)), alto: Math.max(1, Math.round(alto * escala)) }
}

/** GIF (puede ser animado) y SVG no se tocan; el resto de imágenes sí. */
export function convieneComprimir(file: Pick<File, 'type' | 'size'>): boolean {
  if (!file.type.startsWith('image/')) return false
  if (file.type === 'image/gif' || file.type === 'image/svg+xml') return false
  return true
}

function nombreJpg(nombre: string): string {
  const base = nombre.replace(/\.[^.]+$/, '') || 'foto'
  return `${base}.jpg`
}

function aBlob(canvas: HTMLCanvasElement, tipo: string, calidad: number): Promise<Blob | null> {
  return new Promise((resolve) => canvas.toBlob(resolve, tipo, calidad))
}

/**
 * Devuelve la foto achicada (JPEG, o PNG si era PNG, para no perder la transparencia de un logo)
 * o el mismo archivo si no hace falta o no se puede. Nunca rechaza.
 */
export async function comprimirParaSubir(
  file: File,
  { maxLado = MAX_LADO_SUBIDA, calidad = CALIDAD_SUBIDA }: { maxLado?: number; calidad?: number } = {},
): Promise<File> {
  if (!convieneComprimir(file)) return file
  if (typeof createImageBitmap !== 'function' || typeof document === 'undefined') return file

  let bitmap: ImageBitmap | null = null
  try {
    // from-image: aplica la orientación EXIF (fotos de celular giradas) antes de dibujar.
    bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' })
    const destino = dimensionesDestino(bitmap.width, bitmap.height, maxLado)
    const achica = destino.ancho !== bitmap.width || destino.alto !== bitmap.height
    const esPng = file.type === 'image/png'

    if (!achica && (esPng || (file.type === 'image/jpeg' && file.size <= UMBRAL_SIN_TOCAR))) return file

    const canvas = document.createElement('canvas')
    canvas.width = destino.ancho
    canvas.height = destino.alto
    const ctx = canvas.getContext('2d')
    if (!ctx) return file
    if (!esPng) {
      // JPEG no tiene transparencia: fondo blanco en vez de negro para PNG/WebP con alfa.
      ctx.fillStyle = '#ffffff'
      ctx.fillRect(0, 0, destino.ancho, destino.alto)
    }
    ctx.imageSmoothingQuality = 'high'
    ctx.drawImage(bitmap, 0, 0, destino.ancho, destino.alto)

    const tipo = esPng ? 'image/png' : 'image/jpeg'
    const blob = await aBlob(canvas, tipo, calidad)
    if (!blob || blob.size === 0) return file
    // Si al recomprimir sin achicar sale más pesada, se queda la original.
    if (!achica && blob.size >= file.size) return file
    return new File([blob], esPng ? file.name : nombreJpg(file.name), { type: tipo, lastModified: file.lastModified })
  } catch {
    return file
  } finally {
    bitmap?.close()
  }
}
