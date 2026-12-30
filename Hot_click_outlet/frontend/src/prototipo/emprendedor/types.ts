import type { EstadoPedidoVendedor } from '@/prototipo/compartido/estadoPedidoVendedor'

/** Nombre real de la categoría del producto (NP-10: antes se forzaba a Tecnología/Ropa/Otro). */
export type CategoriaProducto = string

export type EstadoPublicacion = 'Publicado' | 'Pausado'

export type ProductoEmprendedor = {
  id: string
  nombre: string
  categoria: CategoriaProducto
  precio: number
  precioCompra: number
  estado: EstadoPublicacion
  stock: number
  recienAgregado: boolean
  descripcion: string
  imagenUrl?: string
  categoriaId?: string
  esPersonalizado?: boolean
  modoPrecioPersonalizado?: string
  precioPersonalizadoMin?: number
  precioPersonalizadoMax?: number
  instruccionesPersonalizacion?: string
  bodegaId?: string
  bodegaNombre?: string
  /** El servidor no envió el dato: el dueño no se lo muestra a este miembro del equipo. */
  ocultaCostos?: boolean
  ocultaExistencias?: boolean
  ocultaBodega?: boolean
}

export type PedidoEmprendedor = {
  id: string
  cliente: string
  total: number
  /** 'Pendiente' = pago confirmado, por despachar (ver estadoPedidoVendedor). */
  estado: EstadoPedidoVendedor
  /** Estado tal como viene del backend (PAGADO, EN_PREPARACION…), en mayúsculas; para mostrar el real (H-83). */
  estadoBackend?: string
  /** Efectivo con retiro sin cobrar: se entrega en vez de despacharse (ver pagaAlRetirar). */
  pagaAlRetirar?: boolean
  /** Retiro en tienda: no se despacha; el vendedor marca «Pedido recibido por el cliente». */
  retiroEnTienda?: boolean
  /** Entrega propia del negocio (sin guía): permite «Marcar como entregado» (R-002). */
  entregaPropia?: boolean
  fecha: string
  direccion: string
  /** NP-18: contacto del cliente (invitado incluido); solo llega en pedidos del propio negocio. */
  telefono?: string
  correo?: string
  /** Pedido de tienda propia esperando que el vendedor confirme el pago. */
  confirmaPago?: boolean
  origen?: string
  productos: { id: string; nombre: string; cantidad: number; precio: number }[]
}

export type BodegaEmprendedor = {
  id: string
  nombre: string
  ubicacion: string
  productos: number
  principal: boolean
  latitud?: number | null
  longitud?: number | null
  envioPropio?: boolean
  envioPropioTarifa?: number
}

export type FormProducto = {
  nombre: string
  precioCompra: string
  precioVenta: string
  descripcion: string
  stock: string
  categoria: CategoriaProducto
  estado: EstadoPublicacion
}
