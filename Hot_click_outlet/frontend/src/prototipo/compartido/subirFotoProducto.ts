import { productService } from '@/services/productService'
import { urlDesdeUpload } from './fotoProductoValidacion'
import { comprimirConMiniatura } from '@/utils/comprimirImagen'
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
  const { archivo, miniatura } = await comprimirConMiniatura(file)
  fd.append('file', archivo)
  // La miniatura viaja en la misma petición y pasa por el mismo filtro de imágenes que la foto grande.
  if (miniatura) fd.append('thumb', miniatura)
  const res = await productService.uploadImage(fd)
  return urlDesdeUpload(res.data)
}
