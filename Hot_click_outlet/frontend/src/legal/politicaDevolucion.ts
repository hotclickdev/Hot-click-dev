import type { Producto } from '@/types/producto'

/** Página con la política completa (es, en, pt). */
export const RUTA_POLITICA_DEVOLUCION = '/politica-devoluciones'

/** Regla de un producto, igual que `PoliticaDevolucion.Regla` en el servidor (que es quien decide). */
export type ReglaDevolucion = 'permitida' | 'noPermitida' | 'personalizado'

export function reglaDelProducto(product: Pick<Producto, 'esPersonalizado' | 'devolucionEnPreparacion'>): ReglaDevolucion {
  if (product.esPersonalizado === true) return 'personalizado'
  return product.devolucionEnPreparacion === true ? 'permitida' : 'noPermitida'
}

/** Lo que informa el servidor en cada pedido (`devolucion`). */
export type DevolucionPedido = { permitida: boolean; motivo?: string | null }

const CLAVE_MOTIVO: Record<string, string> = {
  PERSONALIZADO_EN_ELABORACION: 'personalizado',
  NEGOCIO_NO_PERMITE: 'negocio',
  EN_ENTREGA: 'entrega',
}

/** Clave i18n del texto que explica por qué ya no se puede; un motivo desconocido usa el texto general. */
export function claveMotivo(motivo: string | null | undefined): string {
  return `politicaDevolucion.motivo.${CLAVE_MOTIVO[motivo ?? ''] ?? 'estado'}`
}

/** El servidor respondió 409 por esta política (`data.codigo` = `DEVOLUCION_…`). */
export function bloqueadoPorPolitica(err: unknown): boolean {
  const codigo = (err as { response?: { data?: { data?: { codigo?: unknown } | null } } } | null)?.response?.data?.data?.codigo
  return typeof codigo === 'string' && codigo.startsWith('DEVOLUCION_')
}
