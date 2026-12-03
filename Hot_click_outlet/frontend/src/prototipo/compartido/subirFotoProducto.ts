import { productService } from '@/services/productService'
import { urlDesdeUpload } from './fotoProductoValidacion'
import { comprimirParaSubir } from '@/utils/comprimirImagen'
import { confirmarAntesDeSubir } from '@/utils/avisoDesnudez/confirmarFoto'

export {
  errorValidacionFoto,
  urlDesdeUpload,
  ACCEPT_FOTO_PRODUCTO,
  MAX_BYTES_FOTO_PRODUCTO,
} from './fotoProductoValidacion'

/** URL de la foto subida, o `null` si el vendedor eligió otra tras el aviso de desnudez. */
export async function subirFotoProducto(file: File): Promise<string | null> {
  if (!(await confirmarAntesDeSubir(file))) return null
  const fd = new FormData()
  fd.append('file', await comprimirParaSubir(file))
  const res = await productService.uploadImage(fd)
  return urlDesdeUpload(res.data)
}
