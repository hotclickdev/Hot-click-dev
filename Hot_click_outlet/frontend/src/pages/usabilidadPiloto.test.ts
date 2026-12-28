import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement, type ReactElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import i18n from '@/i18n'
import { formatoColon } from '@/theme/formatoColon'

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
const ver = vi.hoisted(() => vi.fn())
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
  ver.mockReset()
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
  { caso: 'confirmar pago', pedido: base, abre: T('despacho.confirmarPago'), clave: 'pago', efecto: alPagar },
  { caso: 'cancelar pedido', pedido: base, abre: T('despacho.cancelarPedido'), clave: 'cancelar', efecto: alCancelar },
  { caso: 'cobrar en efectivo al entregar', pedido: efectivoAlRetirar, abre: T('retiroTienda.recibidoPorCliente'), clave: 'cobro', efecto: alEntregar },
]

describe.each(Object.entries(VISTAS))('US-04: un toque no alcanza (%s)', (_nombre, vista) => {
  beforeEach(() => { alPagar.mockReset(); alCancelar.mockReset(); alEntregar.mockReset() })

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
  'despacho.cancelarPedido',
  'despacho.confirmar.pago',
  'despacho.confirmar.pagoSi',
  'despacho.confirmar.cancelar',
  'despacho.confirmar.cancelarSi',
  'despacho.confirmar.cobro',
  'despacho.confirmar.cobroSi',
  'despacho.confirmar.volver',
  'entregaNegocio.pregunta',
  'entregaNegocio.confirmar',
  'pos.venta.quitarProducto',
  'repartidorRuta.sinSenal',
  'repartidorRuta.sinSenalSinRuta',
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
      for (const clave of ['despacho.confirmar.pago', 'despacho.confirmar.cancelar', 'despacho.confirmar.cobro']) {
        expect(T(clave, { monto: '₡12.500' }, lng)).toContain('₡12.500')
      }
    }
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
  const resultadoDe = (nodos: Nodo[]) => (tarjeta(nodos)?.props.parada as typeof parada | undefined)?.resultado

  function diferido<T>() {
    let resolver!: (valor: T) => void
    let rechazar!: (error: unknown) => void
    const promesa = new Promise<T>((res, rej) => { resolver = res; rechazar = rej })
    return { promesa, resolver, rechazar }
  }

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
    expect(hayTexto(despues, T('repartidorRuta.sinSenal'))).toBe(true)
    expect(hayTexto(despues, T('repartidorRuta.invalido'))).toBe(false)
    expect(boton(despues, T('repartidorRuta.reintentar'))).toBeDefined()
  })

  it('lo recién guardado se ve aunque no haya señal para releer, sin aviso de conexión', async () => {
    const antes = await abrir()
    ver.mockRejectedValueOnce(sinRed)
    ;(tarjeta(antes)?.props.alGuardar as (r: string) => void)('ENTREGADO')
    await esperar()

    const despues = pintar()
    expect(resultadoDe(despues)).toBe('ENTREGADO')
    expect(hayTexto(despues, T('repartidorRuta.sinSenal'))).toBe(false)
    expect(hayTexto(despues, T('repartidorRuta.sinSenalSinRuta'))).toBe(false)
  })

  it('una lectura vieja que llega tarde no pisa lo recién guardado', async () => {
    const antes = await abrir()
    const vieja = diferido<typeof ruta>()
    const nueva = diferido<typeof ruta>()
    ver.mockReturnValueOnce(vieja.promesa).mockReturnValueOnce(nueva.promesa)

    ;(tarjeta(antes)?.props.alCambiar as () => void)()
    ;(tarjeta(antes)?.props.alGuardar as (r: string) => void)('ENTREGADO')
    nueva.resolver({ ...ruta, paradas: [{ ...parada, resultado: 'ENTREGADO' }] })
    await esperar()
    vieja.resolver(ruta)
    await esperar()

    expect(resultadoDe(pintar())).toBe('ENTREGADO')
  })

  it('sin señal al abrir no dice que el enlace no sirve, y reintentar carga la ruta', async () => {
    ver.mockRejectedValueOnce(sinRed)
    pintar()
    await esperar()
    const nodos = pintar()
    expect(hayTexto(nodos, T('repartidorRuta.sinSenalSinRuta'))).toBe(true)
    expect(hayTexto(nodos, T('repartidorRuta.invalido'))).toBe(false)

    ver.mockResolvedValueOnce(ruta)
    pulsar(nodos, T('repartidorRuta.reintentar'))
    await esperar()
    expect(tarjeta(pintar())).toBeDefined()
  })

  it('el 404 del servidor sí es enlace no disponible', async () => {
    const antes = await abrir()
    ver.mockRejectedValueOnce(enlaceVencido)
    ;(tarjeta(antes)?.props.alCambiar as () => void)()
    await esperar()

    const despues = pintar()
    expect(hayTexto(despues, T('repartidorRuta.invalido'))).toBe(true)
    expect(tarjeta(despues)).toBeUndefined()
  })
})
