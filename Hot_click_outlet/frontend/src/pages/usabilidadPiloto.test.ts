import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement, type ReactElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import i18n from '@/i18n'
import { formatoColon } from '@/theme/formatoColon'

// Piloto: US-03 (quitar en la caja desde el celular) y US-04 (confirmar antes de mover plata).

/** El proyecto prueba en Node, sin DOM: este mini-montaje guarda el estado entre pintados para tocar botones. */
const hooks = vi.hoisted(() => {
  const celdas: unknown[] = []
  let i = 0
  return {
    reiniciar() { celdas.length = 0; i = 0 },
    nuevoPintado() { i = 0 },
    useState(inicial: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = inicial
      return [celdas[n], (valor: unknown) => {
        celdas[n] = typeof valor === 'function' ? (valor as (v: unknown) => unknown)(celdas[n]) : valor
      }]
    },
    useRef(inicial: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = { current: inicial }
      return celdas[n]
    },
    useCallback(fn: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = fn
      return celdas[n]
    },
    // El efecto de carga corre una sola vez.
    useEffect(efecto: () => void) {
      const n = i++
      if (n in celdas) return
      celdas[n] = true
      efecto()
    },
  }
})
const traduccion = vi.hoisted(() => ({
  t: (clave: string) => clave,
  language: 'es',
}))

vi.mock('react', async (original) => ({
  ...(await original<typeof import('react')>()),
  useState: hooks.useState,
  useRef: hooks.useRef,
  useCallback: hooks.useCallback,
  useEffect: hooks.useEffect,
}))
vi.mock('react-i18next', () => ({
  initReactI18next: { type: '3rdParty', init() {} },
  useTranslation: () => ({ t: traduccion.t, i18n: traduccion }),
}))
vi.mock('react-router-dom', () => ({ useParams: () => ({ token: 'enlace' }), useNavigate: () => () => {}, Link: () => null }))
vi.mock('@/services/api', () => ({ default: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
// Quien puede editar: el mini-montaje no ejecuta hooks del store. El lector se prueba en pedidoDetalleLector.
vi.mock('@/utils/capacidades', async (original) => ({
  ...(await original<typeof import('@/utils/capacidades')>()),
  usePuede: () => true,
}))

import CartItem from './admin/pos/CartItem'
import ConfirmarAccionPedido from '@/prototipo/compartido/ConfirmarAccionPedido'
import { DetallePedidoContenido } from '@/prototipo/compartido/PedidoDetallePage'
import DespacharPedidoVista from '@/prototipo/emprendedor/pages/DespacharPedidoVista'
import { PLAN_PYME } from '@/prototipo/compartido/plan'
import type { PedidoEmprendedor } from '@/prototipo/emprendedor/types'

traduccion.t = (clave: string, opciones?: Record<string, unknown>) => String(i18n.t(clave, opciones))
traduccion.language = i18n.language || 'es'

const T = (clave: string, opciones?: Record<string, unknown>, lng = 'es') =>
  String(i18n.t(clave, { ...opciones, lng }))

type Props = { children?: ReactNode; onClick?: () => void; [clave: string]: unknown }
type Nodo = ReactElement<Props>

/** Árbol plano; la confirmación se pinta por dentro para llegar a sus botones. */
function aplanar(nodo: ReactNode): Nodo[] {
  if (Array.isArray(nodo)) return nodo.flatMap(aplanar)
  if (!nodo || typeof nodo !== 'object' || !('props' in nodo)) return []
  const elemento = nodo as Nodo
  const hijos = elemento.type === ConfirmarAccionPedido
    ? ConfirmarAccionPedido(elemento.props as unknown as Parameters<typeof ConfirmarAccionPedido>[0])
    : elemento.props.children
  return [elemento, ...aplanar(hijos)]
}

const textos = (nodo: ReactNode): string[] => (Array.isArray(nodo) ? nodo.flatMap(textos) : typeof nodo === 'string' ? [nodo] : [])
const boton = (nodos: Nodo[], texto: string) => nodos.find((n) => n.props.onClick && textos(n.props.children).includes(texto))
const hayTexto = (nodos: Nodo[], texto: string) => nodos.some((n) => textos(n.props.children).includes(texto))
function pulsar(nodos: Nodo[], texto: string) {
  const encontrado = boton(nodos, texto)
  expect(encontrado, `No se encontró el botón «${texto}»`).toBeDefined()
  expect(typeof encontrado?.props.onClick).toBe('function')
  ;(encontrado?.props.onClick as () => void)()
}

beforeEach(() => {
  hooks.reiniciar()
})

describe('US-03: quitar un producto en la caja desde el celular', () => {
  it('el botón se ve siempre, mide 44 px y dice qué quita', () => {
    const html = renderToStaticMarkup(createElement(CartItem, {
      item: { id: 1, nombre: 'Café', precio: 1000, precioOriginal: 1000, cantidad: 1, stockActual: 5 },
      onSetCantidad: () => {}, onSetPrecio: () => {}, onRemove: () => {},
    } as unknown as Parameters<typeof CartItem>[0]))
    const marca = `aria-label="${T('pos.venta.quitarProducto', { nombre: 'Café' })}"`
    const pos = html.indexOf(marca)
    expect(pos, 'el botón debe tener su aria-label traducido con el nombre').toBeGreaterThan(-1)
    const quitar = html.slice(html.lastIndexOf('<button', pos), html.indexOf('>', pos) + 1)
    expect(quitar).toContain('size-11')
    expect(quitar).not.toContain('opacity-0')
  })
})

const base: PedidoEmprendedor = {
  id: '5', cliente: 'Ana', total: 12500, estado: 'Esperando pago', estadoBackend: 'PENDIENTE',
  fecha: '2026-12-28T10:00:00', direccion: 'San José', productos: [], confirmaPago: true,
}
const efectivoAlRetirar: PedidoEmprendedor = {
  ...base, estado: 'Pendiente', estadoBackend: 'PENDIENTE_COMPROBANTE', retiroEnTienda: true, pagaAlRetirar: true, confirmaPago: false,
}
const pagadoConRetiro: PedidoEmprendedor = { ...efectivoAlRetirar, estadoBackend: 'PAGADO', pagaAlRetirar: false }

const alPagar = vi.fn()
const alEntregar = vi.fn()

const VISTAS = {
  emprendedor: (pedido: PedidoEmprendedor) => DespacharPedidoVista({
    pedido, guia: '', onGuia: () => {}, marcando: false, error: null, onMarcar: () => {},
    onConfirmarPago: alPagar, onCancelar: () => {}, onEntregar: alEntregar,
  }),
  'PyME y Negocio Plus': (pedido: PedidoEmprendedor) => DetallePedidoContenido({
    pedido: { ...pedido, items: [] }, plan: PLAN_PYME, ruta: () => '/', onConfirmarEnvio: () => {}, onEntregado: () => {},
    onConfirmarPago: alPagar, onCancelar: () => {}, onEntregar: alEntregar, marcando: false, errorMarca: null,
  }),
}

const ACCIONES = [
  { caso: 'confirmar pago', pedido: base, abre: T('despacho.confirmarPago'), clave: 'pago', efecto: alPagar },
  { caso: 'cobrar en efectivo al entregar', pedido: efectivoAlRetirar, abre: T('retiroTienda.recibidoPorCliente'), clave: 'cobro', efecto: alEntregar },
]

describe.each(Object.entries(VISTAS))('US-04: un toque no alcanza (%s)', (_nombre, vista) => {
  beforeEach(() => { alPagar.mockReset(); alEntregar.mockReset() })

  const pintar = (pedido: PedidoEmprendedor) => {
    hooks.nuevoPintado()
    return aplanar(vista(pedido))
  }

  it.each(ACCIONES)('$caso: pregunta primero, se puede volver y recién el «Sí» lo ejecuta', ({ pedido, abre, clave, efecto }) => {
    pulsar(pintar(pedido), abre)
    expect(efecto).not.toHaveBeenCalled()

    let nodos = pintar(pedido)
    const pregunta = T(`despacho.confirmar.${clave}`, { monto: formatoColon(pedido.total) })
    expect(hayTexto(nodos, pregunta)).toBe(true)
    pulsar(nodos, T('despacho.confirmar.volver'))
    expect(boton(pintar(pedido), abre)).toBeDefined()

    pulsar(pintar(pedido), abre)
    nodos = pintar(pedido)
    pulsar(nodos, T(`despacho.confirmar.${clave}Si`))
    expect(efecto).toHaveBeenCalledTimes(1)
    const despues = pintar(pedido)
    expect(hayTexto(despues, pregunta)).toBe(false)
    expect(boton(despues, abre)).toBeDefined()
  })

  it('un retiro ya pagado no habla de cobrar', () => {
    pulsar(pintar(pagadoConRetiro), T('retiroTienda.recibidoPorCliente'))
    const nodos = pintar(pagadoConRetiro)
    expect(hayTexto(nodos, T('entregaNegocio.pregunta'))).toBe(true)
    expect(hayTexto(nodos, T('despacho.confirmar.cobro', { monto: formatoColon(pagadoConRetiro.total) }))).toBe(false)
    expect(hayTexto(nodos, T('despacho.confirmar.cobroSi'))).toBe(false)
    expect(alEntregar).not.toHaveBeenCalled()
  })
})

const CLAVES_PILOTO = [
  'despacho.confirmarPago',
  'despacho.confirmar.pago',
  'despacho.confirmar.pagoSi',
  'despacho.confirmar.cobro',
  'despacho.confirmar.cobroSi',
  'despacho.confirmar.volver',
  'entregaNegocio.pregunta',
  'entregaNegocio.confirmar',
  'pos.venta.quitarProducto',
  'repartidorRuta.sinSenal',
  'repartidorRuta.reintentar',
]

describe('textos del piloto en es, en y pt', () => {
  it.each(['es', 'en', 'pt'])('%s tiene todas las claves traducidas', (lng) => {
    for (const clave of CLAVES_PILOTO) {
      const texto = T(clave, { nombre: 'Café', monto: '₡12.500' }, lng)
      expect(texto, `${lng}: ${clave}`).not.toBe(clave)
      expect(texto.trim(), `${lng}: ${clave}`).not.toBe('')
    }
  })

  it('las preguntas interpolan el monto en los tres idiomas', () => {
    for (const lng of ['es', 'en', 'pt']) {
      for (const clave of ['despacho.confirmar.pago', 'despacho.confirmar.cobro']) {
        expect(T(clave, { monto: '₡12.500' }, lng)).toContain('₡12.500')
      }
    }
  })
})
