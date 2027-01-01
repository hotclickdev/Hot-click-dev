import { useEffect, useState } from 'react'
import { orderService } from '@/services/orderService'
import type { Pedido } from '@/types/pedido'
import type { PedidoEmprendedor } from '@/prototipo/emprendedor/types'
import { aPedidoEmprendedor } from './pedidosVendedorApi'

/** `GET /pedidos/:id` devuelve la entidad: el comprador y los productos vienen anidados, no como en el listado. */
type PedidoEntidad = Omit<Pedido, 'items' | 'estado'> & {
  estado?: number
  clienteNombre?: string | null
  usuarioFinal?: { nombre?: string | null; correo?: string | null; telefono?: string | null } | null
  items?: Array<{
    cantidad?: number
    precioUnitarioMomento?: number
    producto?: { id?: number; nombreProducto?: string } | null
  }>
}

export function pedidoDesdeEntidad(entidad: PedidoEntidad): PedidoEmprendedor {
  const { usuarioFinal, clienteNombre, items, ...resto } = entidad
  const pedido = {
    ...resto,
    // La entidad trae además `estado` numérico (BaseEntity); el del pedido es `estadoPedido`.
    estado: entidad.estadoPedido,
    nombreCliente: clienteNombre?.trim() || usuarioFinal?.nombre || '—',
    clienteCorreo: usuarioFinal?.correo ?? undefined,
    clienteTel: entidad.clienteTel?.trim() || usuarioFinal?.telefono || undefined,
    items: (items ?? []).map((item) => ({
      productoId: item.producto?.id,
      nombreProducto: item.producto?.nombreProducto,
      cantidad: item.cantidad,
      precioUnitario: item.precioUnitarioMomento,
    })),
  }
  return aPedidoEmprendedor(pedido)
}

/**
 * El listado trae solo los pedidos más recientes. Con `buscar` en true (no está en el listado) pide ese pedido
 * por su id; el backend responde 403 si es de otro negocio y la pantalla queda en «no encontramos ese pedido».
 */
export function usePedidoFueraDeLista(id: string | undefined, buscar: boolean) {
  const [resultado, setResultado] = useState<{ id: string; pedido?: PedidoEmprendedor } | null>(null)
  const pedir = buscar && /^\d+$/.test(id ?? '')

  useEffect(() => {
    if (!pedir || !id) return
    let vivo = true
    orderService.getById(id)
      .then(({ data }) => {
        // El interceptor de `api` ya abrió el ResponseDTO: `data` es la entidad.
        const entidad = data as PedidoEntidad | undefined
        if (vivo) setResultado({ id, pedido: entidad ? pedidoDesdeEntidad(entidad) : undefined })
      })
      .catch((err: unknown) => {
        console.error('[pedidoFueraDeLista]', err)
        if (vivo) setResultado({ id })
      })
    return () => { vivo = false }
  }, [pedir, id])

  const listo = resultado !== null && resultado.id === id
  return { pedido: pedir && listo ? resultado.pedido : undefined, cargando: pedir && !listo }
}
