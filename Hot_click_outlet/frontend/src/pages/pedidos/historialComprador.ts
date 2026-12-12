import { orderService } from '@/services/orderService'
import type { Id } from '@/types/api'
import { cargarPaginasPedidos, PAQUETES_POR_CONSULTA } from './cargarPaginasPedidos'
import { pedidosDesdeRespuesta, type PedidoCliente } from './pedidoHelpers'

/**
 * Todo el historial del comprador (todas las páginas del servidor, hasta el tope de `cargarPaginasPedidos`).
 *
 * «Mis pedidos» pedía una sola página y filtraba en el navegador solo esa: con más pedidos que una página, el
 * filtro «Entregados» decía «No tenés pedidos en este estado» aunque hubiera entregas en la página 2 (QA H-60), y un
 * enlace directo `?pedido=<número>` a un pedido de otra página mostraba «No encontramos ese pedido» (QA H-62).
 */
export function cargarHistorialComprador(userId: Id, porPagina = PAQUETES_POR_CONSULTA): Promise<PedidoCliente[]> {
  return cargarPaginasPedidos((pagina) =>
    orderService.getByUser(userId, pagina, porPagina).then(({ data }) => pedidosDesdeRespuesta(data)))
}
