import { productService } from '@/services/productService'
import { urlDesdeUpload } from './fotoProductoValidacion'
import { comprimirConMiniatura } from '@/utils/comprimirImagen'
import { subirMiniaturaEnSegundoPlano } from '@/utils/subirMiniatura'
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
  const res = await productService.uploadImage(fd)
  const url = urlDesdeUpload(res.data)
  subirMiniaturaEnSegundoPlano(url, miniatura)
  return url
}
