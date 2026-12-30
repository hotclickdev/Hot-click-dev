import type { Id, JsonBody } from './api'

export type EstadoPedido = string

export type PedidoCreate = JsonBody

export type LineaPedido = {
  productoId: Id
  cantidad: number
}

export type PedidoTiendaInvitado = {
  nombreCliente?: string
  correoCliente?: string
  telefonoCliente?: string
  direccionEntrega?: string
  metodoPago?: string
  metodoEnvio?: string
  notas?: string
  items: LineaPedido[]
}

/** Forma de entrega de un paquete puntual dentro de un checkout multivendedor. */
export type EnvioPaqueteDTO = {
  /** Solo si el paquete tiene bodega real; sin bodega el backend resuelve la de origen. */
  bodegaId?: number
  metodoEnvio: string
  notas?: string | null
}

export type CheckoutPayload = {
  items?: unknown[]
  metodoEnvio?: string
  bodegaId?: Id | null
  /** Forma de entrega por paquete (uno por bodega/vendedor) — precede al `metodoEnvio` global. */
  envios?: EnvioPaqueteDTO[]
  notas?: string | null
  /** Dirección de entrega (señas, cantón, provincia); el pedido la guarda para los correos. */
  direccionEntrega?: string | null
  provincia?: string
  canton?: string
  provider?: string
  /** SINPE por ONVO: identificación (formato según tipo), tipo ONVO 0-5/9 y SINPE del comprador (+506########). */
  sinpeIdentificacion?: string
  sinpeTipoIdentificacion?: number
  sinpeTelefono?: string
  guestEmail?: string
  /** Nombre que escribió el comprador sin cuenta; va en el pedido. Máximo 100. */
  guestName?: string
  /** Token del QR del POS — al pagar, marca la sesión del cajero como PAGADO. */
  posQrToken?: string
  /** M4: el comprador pidió factura electrónica (sin la bandera es tiquete). */
  facturaElectronica?: boolean
  [key: string]: unknown
}

/** Línea de pedido en respuestas admin / detalle. */
export type ItemPedido = {
  productoId?: Id
  nombreProducto?: string
  nombre?: string
  imagenUrl?: string | null
  categoriaId?: Id | null
  categoriaNombre?: string
  cantidad?: number | string
  precioUnitario?: number | string
  precio?: number | string
}

/** Pedido tal como llega al panel admin y al listado. */
export type Pedido = {
  id?: Id
  numeroPedido?: string
  fechaCreacion?: string
  fechaPedido?: string
  estado?: EstadoPedido
  estadoPedido?: EstadoPedido
  total?: number
  totalPedido?: number
  subtotal?: number
  metodoPago?: string
  metodoEnvio?: string
  origen?: string
  costoEnvio?: number | null
  /** MED-5: destino validado por el servidor y zona/tarifa cobradas. */
  destinoProvincia?: string | null
  destinoCanton?: string | null
  envioZona?: 'GAM' | 'FUERA_GAM' | 'EXPRESS' | null
  envioMontoZona?: number | null
  numeroGuia?: string | null
  /** Compras con productos de varios vendedores comparten este código — un pago, un paquete por vendedor. */
  grupoPago?: string | null
  notas?: string | null
  nombreCliente?: string
  clienteCorreo?: string
  clienteTel?: string
  clienteId?: Id | null
  tipoEntrega?: string
  items?: ItemPedido[]
  notificaciones?: unknown[]
}
