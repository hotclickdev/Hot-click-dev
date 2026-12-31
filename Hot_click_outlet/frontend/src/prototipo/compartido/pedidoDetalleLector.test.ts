import { describe, it, expect, vi, beforeEach } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import DespacharPedidoVista from '@/prototipo/emprendedor/pages/DespacharPedidoVista'
import type { PedidoEmprendedor } from '@/prototipo/emprendedor/types'
import { DetallePedidoContenido } from './PedidoDetallePage'

// SSR lee el snapshot inicial de zustand: se simula el selector del store.
type Sesion = { capacidades: readonly string[] | null }
let sesion: Sesion = { capacidades: null }
vi.mock('@/store/authStore', () => ({
  default: (sel: (s: Sesion) => unknown) => sel(sesion),
}))

const PEDIDO = {
  id: '9', estado: 'Pendiente', cliente: 'Cliente Falso', direccion: 'Calle 1', total: 10000, fecha: '2026-12-29T12:00:00',
  items: [], productos: [],
} as unknown as PedidoEmprendedor

const nada = () => undefined
const enRouter = (hijo: ReturnType<typeof createElement>) => renderToStaticMarkup(createElement(MemoryRouter, null, hijo))

const vistas = {
  'PyME y Plus': () => enRouter(createElement(DetallePedidoContenido, {
    pedido: PEDIDO as never, plan: { id: 'pyme' } as never, ruta: () => '/pyme', marcando: false, errorMarca: null,
    onConfirmarEnvio: nada, onEntregar: nada, onEntregado: nada, onConfirmarPago: nada, onCancelar: nada,
  })),
  Emprendedor: () => enRouter(createElement(DespacharPedidoVista, {
    pedido: PEDIDO, guia: '', onGuia: nada, marcando: false, error: null, onMarcar: nada, onEntregado: nada,
  })),
}

describe.each(Object.entries(vistas))('detalle de pedido (%s) según capacidades', (_plan, html) => {
  beforeEach(() => { sesion = { capacidades: null } })

  it('el lector no ve el botón de envío', () => {
    sesion = { capacidades: ['pedidos', 'productos', 'stock', 'clientes'] }
    expect(html()).not.toContain('Ya lo envié')
  })

  it('quien puede editar sí lo ve', () => {
    sesion = { capacidades: ['pedidos', 'editar'] }
    expect(html()).toContain('Ya lo envié')
  })
})
