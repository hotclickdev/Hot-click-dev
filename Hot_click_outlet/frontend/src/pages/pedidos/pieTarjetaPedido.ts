import { fechaCorta } from '../perfil/cuenta/cuentaHelpers'
import { aFecha, partesFecha } from './fechasPedido'
import { paquetesEntregados, type PedidoComprador } from './pedidoVistaHelpers'
import type { Traducir } from './textosPedido'

/**
 * Línea del pie de cada tarjeta de «Mis pedidos»: Figma `28:1358` (varios paquetes) y `28:1376` / `28:1394` (un paquete).
 *
 * «Entregado el …» usa `partesFecha` porque el texto pide `{{dia}}` y `{{mes}}`: pasarle `{ fecha }` dejaba el
 * texto literal «Entregado el {{dia}} de {{mes}}» en todo pedido entregado (QA H-61).
 */
export function pieTarjetaPedido(t: Traducir, pedido: PedidoComprador, idioma: string): string {
  if (pedido.paquetes.length > 1) {
    return t('misPedidos.resumenPaquetes', {
      paquetes: t('misPedidos.paquetes', { count: pedido.paquetes.length }),
      entregados: t('misPedidos.paquetesEntregados', { count: paquetesEntregados(pedido) }),
    })
  }
  const unico = pedido.paquetes[0]
  switch (pedido.estado) {
    case 'ENTREGADO': {
      const fecha = aFecha(unico.fechaEntregaReal ?? unico.fechaPedido)
      return fecha ? t('misPedidos.pie.entregadoEl', { ...partesFecha(fecha, idioma) }) : t('misPedidos.pie.entregado')
    }
    case 'ENVIADO': {
      const llegada = fechaCorta(unico.fechaEntregaEstimada, idioma)
      return llegada ? t('misPedidos.pie.llegaEl', { fecha: llegada }) : t('misPedidos.pie.enCamino')
    }
    case 'LISTO_RETIRO': return t('misPedidos.pie.listoRetiro')
    case 'EN_PREPARACION': return t('misPedidos.pie.enPreparacion')
    case 'PAGADO': return t('misPedidos.pie.pagado')
    case 'CANCELADO': return t('misPedidos.pie.cancelado')
    default: return t('misPedidos.pie.pendiente')
  }
}
