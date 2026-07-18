// Ciclo de vida canónico de un pedido — única fuente de verdad de las claves.
// Los labels visibles son responsabilidad de cada pantalla (i18n en AdminOrders,
// texto de cliente en MisPedidos); acá solo viven las claves y su orden.
export const ORDER_STATUSES = [
  'PENDIENTE',
  'PAGADO',
  'EN_PREPARACION',
  'LISTO_RETIRO',
  'ENVIADO',
  'ENTREGADO',
  'COMPLETADO',
  'CANCELADO',
]

// Secuencia de etapas del tracker según tipo de entrega (CANCELADO es terminal, no es etapa)
export const ORDER_FLOW_RETIRO = ['PENDIENTE', 'PAGADO', 'EN_PREPARACION', 'LISTO_RETIRO', 'ENTREGADO', 'COMPLETADO']
export const ORDER_FLOW_ENVIO  = ['PENDIENTE', 'PAGADO', 'EN_PREPARACION', 'ENVIADO', 'ENTREGADO', 'COMPLETADO']
