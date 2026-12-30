import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { describe, expect, it } from 'vitest'
import '@/i18n'
import DespacharPedidoVista from '@/prototipo/emprendedor/pages/DespacharPedidoVista'
import type { PedidoEmprendedor } from '@/prototipo/emprendedor/types'
import { DetallePedidoContenido } from './PedidoDetallePage'
import PedidosListaVista from './PedidosListaVista'
import { hoyCR } from './pedidosFechas'
import { PLAN_PYME } from './plan'

// Piloto E7: un retiro en tienda se mostraba como envío («Enviar a: … —»).

const base: PedidoEmprendedor = {
  id: '1', cliente: 'Ana Mora', total: 8000, estado: 'Pendiente', estadoBackend: 'PAGADO',
  fecha: `${hoyCR()}T10:00:00`, direccion: '', productos: [],
}
const retiro: PedidoEmprendedor = { ...base, retiroEnTienda: true }
const envio: PedidoEmprendedor = { ...base, direccion: 'San José' }

const conRouter = (nodo: ReactNode) =>
  renderToStaticMarkup(createElement(StaticRouter, { location: '/pedidos' }, nodo))
const nada = () => {}

const vistaEmprendedor = (pedido: PedidoEmprendedor) => conRouter(createElement(DespacharPedidoVista, {
  pedido, guia: '', onGuia: nada, marcando: false, error: null, onMarcar: nada,
}))
const vistaPlanes = (pedido: PedidoEmprendedor) => conRouter(createElement(DetallePedidoContenido, {
  pedido: { ...pedido, items: [] }, plan: PLAN_PYME, ruta: () => '/', onConfirmarEnvio: nada, onEntregar: nada,
  onEntregado: nada, onConfirmarPago: nada, onCancelar: nada, marcando: false, errorMarca: null,
}))
const lista = (pedido: PedidoEmprendedor) => conRouter(createElement(PedidosListaVista, {
  pedidos: [{ ...pedido, items: [] }], cargando: false, error: null, hrefPedido: () => '/', encabezado: null,
}))

describe('retiro en tienda: se dice «Retiro en tienda», no «Enviar a»', () => {
  it('detalle del emprendedor', () => {
    const html = vistaEmprendedor(retiro)
    expect(html).toContain('Retiro en tienda')
    expect(html).toContain('El cliente lo retira en tu tienda.')
    expect(html).toContain('Ana Mora')
    expect(html).not.toContain('Enviar a')
  })

  it('un envío sigue igual', () => {
    const html = vistaEmprendedor(envio)
    expect(html).toContain('Enviar a')
    expect(html).toContain('San José')
    expect(html).not.toContain('Retiro en tienda')
  })

  it('detalle de PyME y Negocio Plus', () => {
    const html = vistaPlanes(retiro)
    expect(html).toContain('Retiro en tienda')
    expect(html).not.toContain('Dirección')
    expect(vistaPlanes(envio)).toContain('Dirección')
  })

  it('tarjeta de la lista', () => {
    expect(lista(retiro)).toContain('Retiro en tienda')
    expect(lista(envio)).not.toContain('Retiro en tienda')
  })
})
