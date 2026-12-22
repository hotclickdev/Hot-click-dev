import { comprimirParaSubir } from '@/utils/comprimirImagen'
import { FOTO_MAX_BYTES, validarFoto, type ValidacionFoto } from './busquedaFoto'

export type FotoPreparada = {
  archivo: File
  /** `heic`: es una foto HEIC/HEIF y este navegador no la sabe abrir. */
  validacion: ValidacionFoto | 'heic'
}

/** Varios navegadores dejan el tipo vacío en los HEIC: ahí decide la extensión. */
export function esHeic(archivo: Pick<File, 'type' | 'name'>): boolean {
  if (/^image\/hei[cf]/i.test(archivo.type)) return true
  return archivo.type === '' && /\.hei[cf]$/i.test(archivo.name)
}

/**
 * Deja la foto lista para `search-by-image`: reduce las de más de 5 MB y convierte HEIC cuando el navegador lo
 * decodifica (Safari). Las demás salen igual, sin recomprimir.
 */
export async function prepararFoto(original: File): Promise<FotoPreparada> {
  if (original.size === 0) return { archivo: original, validacion: 'vacia' }
  const heic = esHeic(original)
  const inicial = validarFoto(original)
  if (!heic && inicial !== 'pesada') return { archivo: original, validacion: inicial }

  // El compresor ignora archivos sin tipo de imagen.
  const entrada = original.type ? original : new File([original], original.name, { type: 'image/heic' })
  const reducida = await comprimirParaSubir(entrada)
  if (heic && esHeic(reducida)) return { archivo: original, validacion: 'heic' }
  return { archivo: reducida, validacion: reducida.size > FOTO_MAX_BYTES ? 'pesada' : validarFoto(reducida) }
}
