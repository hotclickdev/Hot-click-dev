import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { ReactElement, ReactNode } from 'react'

/**
 * El proyecto prueba en Node, sin DOM. Este mini-montaje guarda los hooks del componente entre pintados para poder
 * tocar sus botones de verdad y desmontarlo.
 */
const hooks = vi.hoisted(() => {
  const celdas: unknown[] = []
  const limpiezas = new Map<number, () => void>()
  let i = 0
  return {
    reiniciar() { celdas.length = 0; limpiezas.clear(); i = 0 },
    nuevoPintado() { i = 0 },
    desmontar() { for (const limpiar of limpiezas.values()) limpiar(); limpiezas.clear() },
    useState(inicial: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = typeof inicial === 'function' ? (inicial as () => unknown)() : inicial
      return [celdas[n], (valor: unknown) => { celdas[n] = valor }]
    },
    useRef(inicial: unknown) {
      const n = i++
      if (!(n in celdas)) celdas[n] = { current: inicial }
      return celdas[n]
    },
    useEffect(efecto: () => (() => void) | void, deps: readonly unknown[]) {
      const n = i++
      const previas = celdas[n] as readonly unknown[] | undefined
      if (previas?.every((d, k) => Object.is(d, deps[k]))) return
      limpiezas.get(n)?.()
      limpiezas.delete(n)
      celdas[n] = deps
      const limpiar = efecto()
      if (limpiar) limpiezas.set(n, limpiar)
    },
  }
})
const ejecutarPaso = vi.hoisted(() => vi.fn())

vi.mock('react', async (original) => ({
  ...(await original<typeof import('react')>()),
  useState: hooks.useState,
  useRef: hooks.useRef,
  useEffect: hooks.useEffect,
}))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (clave: string) => clave }) }))
vi.mock('react-router-dom', () => ({ Link: () => null }))
vi.mock('./CampoGuiaCorreos', () => ({ default: () => null }))
vi.mock('./estadoPedidoVendedor', () => ({ mensajeErrorDespacho: (_err: unknown, texto: string) => texto }))
vi.mock('./pedidosVendedorApi', () => ({ ejecutarPaso }))

import PasoSiguientePedido, { MS_PARA_DESHACER } from './PasoSiguientePedido'
import type { PedidoParaPasos } from './entregasPasos'

type Nodo = ReactElement<{ children?: ReactNode; onClick?: () => void }>

const onHecho = vi.fn()
const PREPARAR = 'entregas.accion.preparar'
const RETIRADO = 'entregas.accion.retirado'
const DESHACER = 'entregas.estado.deshacer'
const PREGUNTA = 'entregas.estado.confirmarCobro'
const SI_COBRE = 'entregas.estado.confirmarCobroSi'
const TODAVIA_NO = 'entregas.estado.confirmarCobroNo'

const porPreparar: PedidoParaPasos & { id: string } = { id: '7', estado: 'Pendiente', estadoBackend: 'PAGADO', retiroEnTienda: true }
const efectivo: PedidoParaPasos & { id: string } = { id: '8', estado: 'Pendiente', estadoBackend: 'PENDIENTE_COMPROBANTE', retiroEnTienda: true, pagaAlRetirar: true }

function aplanar(nodo: ReactNode): Nodo[] {
  if (Array.isArray(nodo)) return nodo.flatMap(aplanar)
  if (!nodo || typeof nodo !== 'object' || !('props' in nodo)) return []
  const elemento = nodo as Nodo
  return [elemento, ...aplanar(elemento.props.children)]
}

function pintar(pedido: typeof porPreparar): Nodo[] {
  hooks.nuevoPintado()
  return aplanar(PasoSiguientePedido({ pedido, onHecho }))
}

const conTexto = (nodos: Nodo[], texto: string) => nodos.find((n) => n.props.children === texto)

function boton(nodos: Nodo[], texto: string): () => void {
  const alTocar = conTexto(nodos, texto)?.props.onClick
  if (!alTocar) throw new Error(`No está el botón ${texto}`)
  return alTocar
}

beforeEach(() => {
  vi.useFakeTimers()
  hooks.reiniciar()
  onHecho.mockReset()
  ejecutarPaso.mockReset().mockResolvedValue(undefined)
})
afterEach(() => { vi.useRealTimers() })

describe('Deshacer', () => {
  it('guarda una vez cuando pasan los 5 s', async () => {
    boton(pintar(porPreparar), PREPARAR)()
    await vi.advanceTimersByTimeAsync(MS_PARA_DESHACER - 1)
    expect(ejecutarPaso).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(1)
    expect(ejecutarPaso).toHaveBeenCalledExactlyOnceWith('preparar', porPreparar, null)
    expect(onHecho).toHaveBeenCalledOnce()
  })

  it('al salir de la pantalla cancela lo pendiente: no guarda nada, ni al salir ni después', async () => {
    boton(pintar(porPreparar), PREPARAR)()
    pintar(porPreparar)
    hooks.desmontar()
    await vi.advanceTimersByTimeAsync(MS_PARA_DESHACER * 2)
    expect(ejecutarPaso).not.toHaveBeenCalled()
    expect(vi.getTimerCount()).toBe(0)
  })

  it('doble clic: programa un solo temporizador y guarda una vez', async () => {
    const tocar = boton(pintar(porPreparar), PREPARAR)
    tocar()
    tocar()
    expect(vi.getTimerCount()).toBe(1)
    await vi.advanceTimersByTimeAsync(MS_PARA_DESHACER * 2)
    expect(ejecutarPaso).toHaveBeenCalledOnce()
  })

  it('doble clic y «Deshacer»: no guarda nada y se puede volver a tocar', async () => {
    const tocar = boton(pintar(porPreparar), PREPARAR)
    tocar()
    tocar()
    boton(pintar(porPreparar), DESHACER)()
    await vi.advanceTimersByTimeAsync(MS_PARA_DESHACER * 2)
    expect(ejecutarPaso).not.toHaveBeenCalled()
    boton(pintar(porPreparar), PREPARAR)()
    await vi.advanceTimersByTimeAsync(MS_PARA_DESHACER)
    expect(ejecutarPaso).toHaveBeenCalledOnce()
  })

  it('si el servidor falla, muestra el error y deja reintentar', async () => {
    const consola = vi.spyOn(console, 'error').mockImplementation(() => {})
    ejecutarPaso.mockRejectedValueOnce(new Error('sin red'))
    boton(pintar(porPreparar), PREPARAR)()
    await vi.advanceTimersByTimeAsync(MS_PARA_DESHACER)
    boton(pintar(porPreparar), 'entregas.estado.reintentar')()
    await vi.advanceTimersByTimeAsync(MS_PARA_DESHACER)
    expect(ejecutarPaso).toHaveBeenCalledTimes(2)
    expect(onHecho).toHaveBeenCalledOnce()
    consola.mockRestore()
  })
})

describe('retiro en efectivo: confirmar el cobro', () => {
  it('tocar el botón solo pregunta; no guarda aunque pase el tiempo', async () => {
    boton(pintar(efectivo), RETIRADO)()
    await vi.advanceTimersByTimeAsync(MS_PARA_DESHACER * 2)
    expect(conTexto(pintar(efectivo), PREGUNTA)).toBeDefined()
    expect(ejecutarPaso).not.toHaveBeenCalled()
  })

  it('«Sí, ya cobré» guarda enseguida y una sola vez, aunque se toque dos veces', async () => {
    boton(pintar(efectivo), RETIRADO)()
    const confirmar = boton(pintar(efectivo), SI_COBRE)
    confirmar()
    confirmar()
    await vi.advanceTimersByTimeAsync(0)
    expect(ejecutarPaso).toHaveBeenCalledExactlyOnceWith('retirado', efectivo, null)
    expect(onHecho).toHaveBeenCalledOnce()
  })

  it('«Todavía no» vuelve al botón sin guardar', async () => {
    boton(pintar(efectivo), RETIRADO)()
    boton(pintar(efectivo), TODAVIA_NO)()
    const nodos = pintar(efectivo)
    expect(conTexto(nodos, PREGUNTA)).toBeUndefined()
    expect(conTexto(nodos, RETIRADO)).toBeDefined()
    await vi.advanceTimersByTimeAsync(MS_PARA_DESHACER * 2)
    expect(ejecutarPaso).not.toHaveBeenCalled()
  })

  it('un retiro ya pagado sigue con «Deshacer», sin preguntar', () => {
    const pagado = { ...porPreparar, estadoBackend: 'LISTO_RETIRO' }
    boton(pintar(pagado), RETIRADO)()
    expect(conTexto(pintar(pagado), PREGUNTA)).toBeUndefined()
    expect(conTexto(pintar(pagado), DESHACER)).toBeDefined()
  })
})
