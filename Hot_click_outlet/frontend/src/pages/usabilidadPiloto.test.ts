import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement, type ReactElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'

// Piloto: US-03 (quitar en la caja desde el celular), US-04 (confirmar antes de mover plata) y US-05 (mala señal).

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
const ver = vi.hoisted(() => vi.fn())

vi.mock('react', async (original) => ({
  ...(await original<typeof import('react')>()),
  useState: hooks.useState,
  useCallback: hooks.useCallback,
  useEffect: hooks.useEffect,
}))
vi.mock('react-i18next', () => ({
  initReactI18next: { type: '3rdParty', init() {} },
  useTranslation: () => ({ t: (clave: string) => clave, i18n: { language: 'es' } }),
}))
vi.mock('react-router-dom', () => ({ useParams: () => ({ token: 'enlace' }), useNavigate: () => () => {}, Link: () => null }))
vi.mock('@/services/api', () => ({ default: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
vi.mock('@/features/repartidor/rutasReparto', async (original) => {
  const real = await original<typeof import('@/features/repartidor/rutasReparto')>()
  return { ...real, repartidorService: { ...real.repartidorService, ver } }
})

import CartItem from './admin/pos/CartItem'
import RepartidorPage from './RepartidorPage'
import ConfirmarAccionPedido from '@/prototipo/compartido/ConfirmarAccionPedido'
import { DetallePedidoContenido } from '@/prototipo/compartido/PedidoDetallePage'
import DespacharPedidoVista from '@/prototipo/emprendedor/pages/DespacharPedidoVista'
import { PLAN_PYME } from '@/prototipo/compartido/plan'
import type { PedidoEmprendedor } from '@/prototipo/emprendedor/types'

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

beforeEach(() => {
  hooks.reiniciar()
  ver.mockReset()
})

describe('US-03: quitar un producto en la caja desde el celular', () => {
  it('el botón se ve siempre, mide 44 px y dice qué quita', () => {
    const html = renderToStaticMarkup(createElement(CartItem, {
      item: { id: 1, nombre: 'Café', precio: 1000, precioOriginal: 1000, cantidad: 1, stockActual: 5 },
      onSetCantidad: () => {}, onSetPrecio: () => {}, onRemove: () => {},
    } as unknown as Parameters<typeof CartItem>[0]))
    const quitar = html.match(/<button[^>]*aria-label="pos\.venta\.quitarProducto"[^>]*>/)?.[0] ?? ''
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
const alCancelar = vi.fn()
const alEntregar = vi.fn()

const VISTAS = {
  emprendedor: (pedido: PedidoEmprendedor) => DespacharPedidoVista({
    pedido, guia: '', onGuia: () => {}, marcando: false, error: null, onMarcar: () => {},
    onConfirmarPago: alPagar, onCancelar: alCancelar, onEntregar: alEntregar,
  }),
  'PyME y Negocio Plus': (pedido: PedidoEmprendedor) => DetallePedidoContenido({
    pedido: { ...pedido, items: [] }, plan: PLAN_PYME, ruta: () => '/', onConfirmarEnvio: () => {}, onEntregado: () => {},
    onConfirmarPago: alPagar, onCancelar: alCancelar, onEntregar: alEntregar, marcando: false, errorMarca: null,
  }),
}

const ACCIONES = [
  { caso: 'confirmar pago', pedido: base, abre: 'Confirmar pago recibido', clave: 'pago', efecto: alPagar },
  { caso: 'cancelar pedido', pedido: base, abre: 'Cancelar pedido', clave: 'cancelar', efecto: alCancelar },
  { caso: 'cobrar en efectivo al entregar', pedido: efectivoAlRetirar, abre: 'retiroTienda.recibidoPorCliente', clave: 'cobro', efecto: alEntregar },
]

describe.each(Object.entries(VISTAS))('US-04: un toque no alcanza (%s)', (_nombre, vista) => {
  beforeEach(() => { alPagar.mockReset(); alCancelar.mockReset(); alEntregar.mockReset() })

  const pintar = (pedido: PedidoEmprendedor) => {
    hooks.nuevoPintado()
    return aplanar(vista(pedido))
  }

  it.each(ACCIONES)('$caso: pregunta primero, se puede volver y recién el «Sí» lo ejecuta', ({ pedido, abre, clave, efecto }) => {
    boton(pintar(pedido), abre)?.props.onClick?.()
    expect(efecto).not.toHaveBeenCalled()

    let nodos = pintar(pedido)
    expect(hayTexto(nodos, `despacho.confirmar.${clave}`)).toBe(true)
    boton(nodos, 'despacho.confirmar.volver')?.props.onClick?.()
    expect(boton(pintar(pedido), abre)).toBeDefined()

    boton(pintar(pedido), abre)?.props.onClick?.()
    nodos = pintar(pedido)
    boton(nodos, `despacho.confirmar.${clave}Si`)?.props.onClick?.()
    expect(efecto).toHaveBeenCalledTimes(1)
  })

  it('un retiro ya pagado no habla de cobrar', () => {
    boton(pintar(pagadoConRetiro), 'retiroTienda.recibidoPorCliente')?.props.onClick?.()
    const nodos = pintar(pagadoConRetiro)
    expect(hayTexto(nodos, 'entregaNegocio.pregunta')).toBe(true)
    expect(hayTexto(nodos, 'despacho.confirmar.cobro')).toBe(false)
    expect(alEntregar).not.toHaveBeenCalled()
  })
})

describe('US-05: con mala señal el repartidor no pierde la ruta', () => {
  const parada = { pedidoId: 9, orden: 1, resultado: 'PENDIENTE' }
  const ruta = { repartidor: 'Luis', fecha: '2026-12-28', paradas: [parada] }
  const sinRed = new Error('Network Error')
  const enlaceVencido = { response: { status: 404 } }

  const pintar = () => {
    hooks.nuevoPintado()
    return aplanar(RepartidorPage())
  }
  const esperar = () => new Promise((listo) => setTimeout(listo, 0))
  const tarjeta = (nodos: Nodo[]) => nodos.find((n) => n.props.parada)

  async function abrir() {
    ver.mockResolvedValueOnce(ruta)
    pintar()
    await esperar()
    return pintar()
  }

  it('si falla la red al releer, la ruta sigue y se ofrece reintentar', async () => {
    const antes = await abrir()
    ver.mockRejectedValueOnce(sinRed)
    ;(tarjeta(antes)?.props.alCambiar as () => void)()
    await esperar()

    const despues = pintar()
    expect(tarjeta(despues)).toBeDefined()
    expect(hayTexto(despues, 'repartidorRuta.sinSenal')).toBe(true)
    expect(hayTexto(despues, 'repartidorRuta.invalido')).toBe(false)
    expect(boton(despues, 'repartidorRuta.reintentar')).toBeDefined()
  })

  it('lo recién guardado se ve aunque no haya señal para releer', async () => {
    const antes = await abrir()
    ver.mockRejectedValueOnce(sinRed)
    ;(tarjeta(antes)?.props.alGuardar as (r: string) => void)('ENTREGADO')
    await esperar()

    expect((tarjeta(pintar())?.props.parada as typeof parada).resultado).toBe('ENTREGADO')
  })

  it('sin señal al abrir no dice que el enlace no sirve, y reintentar carga la ruta', async () => {
    ver.mockRejectedValueOnce(sinRed)
    pintar()
    await esperar()
    const nodos = pintar()
    expect(hayTexto(nodos, 'repartidorRuta.sinSenalSinRuta')).toBe(true)
    expect(hayTexto(nodos, 'repartidorRuta.invalido')).toBe(false)

    ver.mockResolvedValueOnce(ruta)
    boton(nodos, 'repartidorRuta.reintentar')?.props.onClick?.()
    await esperar()
    expect(tarjeta(pintar())).toBeDefined()
  })

  it('el 404 del servidor sí es enlace no disponible', async () => {
    const antes = await abrir()
    ver.mockRejectedValueOnce(enlaceVencido)
    ;(tarjeta(antes)?.props.alCambiar as () => void)()
    await esperar()

    const despues = pintar()
    expect(hayTexto(despues, 'repartidorRuta.invalido')).toBe(true)
    expect(tarjeta(despues)).toBeUndefined()
  })
})
