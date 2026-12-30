export type OpcionBodega = Readonly<{ id: string; nombre: string }>

/**
 * Bodega que queda marcada al abrir el paso de stock: la que ya estaba elegida si sigue existiendo;
 * si no, la primera (la principal). Sin bodegas devuelve '' y el servidor decide.
 */
export function bodegaInicial(opciones: readonly OpcionBodega[], actual: string): string {
  if (opciones.some((o) => o.id === actual)) return actual
  return opciones[0]?.id ?? ''
}
