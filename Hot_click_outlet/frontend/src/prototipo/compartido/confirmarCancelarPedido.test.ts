import { createElement, type ReactElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import '@/i18n'
import DespacharPedidoVista from '@/prototipo/emprendedor/pages/DespacharPedidoVista'
import type { PedidoEmprendedor } from '@/prototipo/emprendedor/types'
import ConfirmarCancelarPedido, { BotonCancelarPedido, PreguntaCancelarPedido } from './ConfirmarCancelarPedido'
import { DetallePedidoContenido } from './PedidoDetallePage'
import { hoyCR } from './pedidosFechas'
import { PLAN_PYME } from './plan'

// NP-18: cancelar un pedido era un solo toque. Ahora el primer toque solo abre la pregunta y
// «Sí, cancelar» llama a la acción una sola vez, en las dos pantallas (PyME/Plus y Emprendedor).

const base: PedidoEmprendedor = {
  id: '7', cliente: 'Ana Mora', total: 8000, estado: 'Esperando pago', estadoBackend: 'PENDIENTE',
  fecha: `${hoyCR()}T10:00:00`, direccion: 'San José', productos: [],
}

const conRouter = (nodo: ReactNode) =>
  renderToStaticMarkup(createElement(StaticRouter, { location: '/pedidos' }, nodo))
const nada = () => {}

const vistaPlanes = () => conRouter(createElement(DetallePedidoContenido, {
  pedido: { ...base, items: [] }, plan: PLAN_PYME, ruta: () => '/', onConfirmarEnvio: nada, onEntregar: nada,
  onEntregado: nada, onConfirmarPago: nada, onCancelar: nada, marcando: false, errorMarca: null,
}))
const vistaEmprendedor = () => conRouter(createElement(DespacharPedidoVista, {
  pedido: base, guia: '', onGuia: nada, marcando: false, error: null, onMarcar: nada, onCancelar: nada,
}))

type Boton = ReactElement<{ onClick?: () => void; disabled?: boolean; className?: string; children?: ReactNode }>

const botonesDe = (nodo: ReactNode): Boton[] => {
  const salida: Boton[] = []
  const visitar = (hijo: unknown): void => {
    if (!hijo || typeof hijo !== 'object') return
    const elemento = hijo as Boton
    if (elemento.type === 'button') salida.push(elemento)
    const { children } = elemento.props
    if (Array.isArray(children)) children.forEach(visitar)
    else visitar(children)
  }
  visitar(nodo)
  return salida
}

const pregunta = (onCancelar: () => void, guardando = false) => {
  const arbol = PreguntaCancelarPedido({ onCancelar, onVolver: vi.fn(), guardando })
  return { si: botonesDe(arbol)[0], volver: botonesDe(arbol)[1] }
}

describe('Las dos pantallas: el primer toque no cancela nada', () => {
  it('detalle compartido (PyME / Plus) arranca en «Cancelar pedido», sin la pregunta', () => {
    const html = vistaPlanes()
    expect(html).toContain('Cancelar pedido')
    expect(html).not.toContain('Sí, cancelar')
    expect(html).not.toContain('¿Cancelar este pedido?')
  })

  it('pantalla del emprendedor arranca en «Cancelar pedido», sin la pregunta', () => {
    const html = vistaEmprendedor()
    expect(html).toContain('Cancelar pedido')
    expect(html).not.toContain('Sí, cancelar')
    expect(html).not.toContain('¿Cancelar este pedido?')
  })

  it('el componente completo también arranca cerrado, aunque la acción esté lista', () => {
    const onCancelar = vi.fn()
    const html = renderToStaticMarkup(createElement(ConfirmarCancelarPedido, { onCancelar, guardando: false }))
    expect(html).toContain('Cancelar pedido')
    expect(html).not.toContain('Sí, cancelar')
    expect(onCancelar).not.toHaveBeenCalled()
  })

  it('«Cancelar pedido» no lleva la acción: solo abrir la pregunta', () => {
    const abrir = vi.fn()
    const boton = BotonCancelarPedido({ onAbrir: abrir, guardando: false }) as Boton
    boton.props.onClick?.()
    expect(abrir).toHaveBeenCalledTimes(1)
  })
})

describe('Pregunta de confirmación: «Sí, cancelar» llama una sola vez', () => {
  it('«Sí, cancelar» llama a la acción de cancelar exactamente una vez', () => {
    const onCancelar = vi.fn()
    const { si } = pregunta(onCancelar)
    expect(si.props.children).toBe('Sí, cancelar')
    si.props.onClick?.()
    expect(onCancelar).toHaveBeenCalledTimes(1)
  })

  it('«No, volver» cierra sin llamar a la acción de cancelar', () => {
    const onCancelar = vi.fn()
    const { volver } = pregunta(onCancelar)
    expect(volver.props.children).toBe('No, volver')
    volver.props.onClick?.()
    expect(onCancelar).not.toHaveBeenCalled()
  })

  it('la pregunta es «¿Cancelar este pedido? No se puede deshacer.»', () => {
    const html = renderToStaticMarkup(createElement(PreguntaCancelarPedido, { onCancelar: vi.fn(), onVolver: vi.fn(), guardando: false }))
    expect(html).toContain('¿Cancelar este pedido? No se puede deshacer.')
  })

  it('mientras guarda, los dos botones quedan deshabilitados y «Sí, cancelar» muestra «Guardando…»', () => {
    const { si, volver } = pregunta(vi.fn(), true)
    expect(si.props.disabled).toBe(true)
    expect(volver.props.disabled).toBe(true)
    expect(si.props.children).toBe('Guardando…')
  })

  it('los tres botones miden al menos 44 px (min-h-11)', () => {
    expect((BotonCancelarPedido({ onAbrir: vi.fn(), guardando: false }) as Boton).props.className).toContain('min-h-11')
    const { si, volver } = pregunta(vi.fn())
    expect(si.props.className).toContain('min-h-11')
    expect(volver.props.className).toContain('min-h-11')
  })
})
