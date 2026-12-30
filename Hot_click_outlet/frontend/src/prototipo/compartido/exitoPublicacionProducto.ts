import type { ResultadoPublicacion } from './catalogoVendedorApi'

export type TextoExito = Readonly<{ titulo: string; mensaje: string }>

const PREFIJO_SERVIDOR = /^Producto creado\s*[—-]\s*/i
const MENSAJE_PAUSADO_POR_DEFECTO = 'Se publica en tu catálogo cuando aprobemos tu negocio.'

/**
 * Texto de la pantalla final al crear un producto. Si el servidor lo dejó pausado (negocio sin aprobar
 * o sin ubicación de despacho) no decimos «publicado»: explicamos por qué todavía no se ve.
 */
export function textoExitoPublicacion(res: ResultadoPublicacion | null): TextoExito {
  if (!res || res.visible) {
    return {
      titulo: 'Producto publicado',
      mensaje: 'Ya está en tu catálogo. Podés seguir editándolo cuando quieras.',
    }
  }
  const motivo = res.mensaje.replace(PREFIJO_SERVIDOR, '').trim()
  const hayMotivo = motivo !== '' && motivo !== res.mensaje.trim()
  const detalle = hayMotivo ? motivo.charAt(0).toUpperCase() + motivo.slice(1) : MENSAJE_PAUSADO_POR_DEFECTO
  return {
    titulo: 'Producto guardado',
    mensaje: `Quedó pausado. ${detalle.endsWith('.') ? detalle : `${detalle}.`}`,
  }
}
