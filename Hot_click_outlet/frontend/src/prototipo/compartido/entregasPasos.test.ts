import { afterEach, describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import type { AxiosAdapter, InternalAxiosRequestConfig } from 'axios'
import '@/i18n'
import api from '@/services/api'
import {
  avanzaSolo,
  contarPorEtapa,
  estadoAlPreparar,
  etapaEntrega,
  filtrarPorEtapa,
  modoEntrega,
  pasoPrincipal,
  pasoSaltar,
  puedePedirHotclick,
  type PedidoParaPasos,
} from './entregasPasos'
import PasoSiguientePedido from './PasoSiguientePedido'
import { ejecutarPaso } from './pedidosVendedorApi'

const retiro = (extra: Partial<PedidoParaPasos> = {}): PedidoParaPasos => ({ estado: 'Pendiente', estadoBackend: 'PAGADO', retiroEnTienda: true, ...extra })
const propia = (extra: Partial<PedidoParaPasos> = {}): PedidoParaPasos => ({ estado: 'Pendiente', estadoBackend: 'PAGADO', entregaPropia: true, ...extra })
const correos = (extra: Partial<PedidoParaPasos> = {}): PedidoParaPasos => ({ estado: 'Pendiente', estadoBackend: 'PAGADO', ...extra })

describe('modoEntrega', () => {
  it('retiro, entrego yo y Correos (todo lo demás)', () => {
    expect(modoEntrega({ retiroEnTienda: true })).toBe('retiro')
    expect(modoEntrega({ pagaAlRetirar: true })).toBe('retiro')
    expect(modoEntrega({ entregaPropia: true })).toBe('propia')
    expect(modoEntrega({})).toBe('correos')
  })
})

describe('etapaEntrega', () => {
  it('pago confirmado sin preparar es «Por preparar»', () => {
    expect(etapaEntrega(correos())).toBe('porPreparar')
    expect(etapaEntrega(correos({ estadoBackend: 'CONFIRMADO' }))).toBe('porPreparar')
  })

  it.each(['PREPARANDO', 'EN_PREPARACION', 'LISTO_RETIRO'])('%s es «Listo»', (estadoBackend) => {
    expect(etapaEntrega(correos({ estadoBackend }))).toBe('listo')
  })

  it('enviado, entregado y cancelado', () => {
    expect(etapaEntrega({ estado: 'Enviado' })).toBe('enCamino')
    expect(etapaEntrega({ estado: 'Entregado' })).toBe('entregado')
    expect(etapaEntrega({ estado: 'Cancelado' })).toBe('cancelado')
  })

  it('esperando pago se ve en «Por preparar» (sin botón)', () => {
    expect(etapaEntrega({ estado: 'Esperando pago' })).toBe('porPreparar')
  })
})

describe('pasoPrincipal: un solo botón por pedido', () => {
  it('retiro: Ya lo preparé → El cliente lo retiró', () => {
    expect(pasoPrincipal(retiro())?.accion).toBe('preparar')
    expect(pasoPrincipal(retiro({ estadoBackend: 'LISTO_RETIRO' }))?.accion).toBe('retirado')
  })

  it('entrego yo: preparar → salir → entregado', () => {
    expect(pasoPrincipal(propia())?.accion).toBe('preparar')
    expect(pasoPrincipal(propia({ estadoBackend: 'PREPARANDO' }))?.accion).toBe('salir')
    expect(pasoPrincipal(propia({ estado: 'Enviado' }))?.accion).toBe('entregadoNegocio')
  })

  it('Correos: preparar → llevarlo a Correos (con guía); en camino no hay botón', () => {
    expect(pasoPrincipal(correos())?.accion).toBe('preparar')
    const listo = pasoPrincipal(correos({ estadoBackend: 'PREPARANDO' }))
    expect(listo?.accion).toBe('correos')
    expect(listo?.guia).toBe(true)
    expect(pasoPrincipal(correos({ estado: 'Enviado' }))).toBeNull()
    expect(avanzaSolo(correos({ estado: 'Enviado' }))).toBe(true)
    expect(avanzaSolo(propia({ estado: 'Enviado' }))).toBe(false)
  })

  it('efectivo al retirar: solo se cierra al retirar (el backend no deja prepararlo antes de cobrar)', () => {
    const efectivo = retiro({ estadoBackend: 'PENDIENTE_COMPROBANTE', pagaAlRetirar: true })
    expect(pasoPrincipal(efectivo)?.accion).toBe('retirado')
    expect(pasoSaltar(efectivo)).toBeNull()
  })

  it('sin botón si espera el pago, está cancelado o entregado', () => {
    expect(pasoPrincipal({ estado: 'Esperando pago' })).toBeNull()
    expect(pasoPrincipal({ estado: 'Cancelado' })).toBeNull()
    expect(pasoPrincipal({ estado: 'Entregado' })).toBeNull()
  })
})

describe('pasoSaltar: preparar nunca es obligatorio', () => {
  it('desde «Por preparar» se puede ir al final', () => {
    expect(pasoSaltar(retiro())?.accion).toBe('retirado')
    expect(pasoSaltar(propia())?.accion).toBe('entregadoNegocio')
    expect(pasoSaltar(correos())?.accion).toBe('correos')
  })

  it('no hay atajo cuando ya está listo o esperando pago', () => {
    expect(pasoSaltar(propia({ estadoBackend: 'PREPARANDO' }))).toBeNull()
    expect(pasoSaltar({ estado: 'Esperando pago' })).toBeNull()
  })
})

describe('estadoAlPreparar', () => {
  it('retiro avisa «listo para retirar»; lo demás pasa a PREPARANDO sin correo', () => {
    expect(estadoAlPreparar({ retiroEnTienda: true })).toBe('LISTO_RETIRO')
    expect(estadoAlPreparar({ retiroEnTienda: false })).toBe('PREPARANDO')
    expect(estadoAlPreparar({})).toBe('PREPARANDO')
  })
})

describe('puedePedirHotclick', () => {
  it('solo a domicilio y mientras el pedido sigue en el negocio', () => {
    expect(puedePedirHotclick(correos())).toBe(true)
    expect(puedePedirHotclick(propia({ estadoBackend: 'PREPARANDO' }))).toBe(true)
    expect(puedePedirHotclick(retiro())).toBe(false)
    expect(puedePedirHotclick(correos({ estado: 'Enviado' }))).toBe(false)
    expect(puedePedirHotclick({ estado: 'Esperando pago' })).toBe(false)
  })
})

describe('filtros y conteo por etapa', () => {
  const lista = [correos(), correos(), propia({ estadoBackend: 'PREPARANDO' }), { estado: 'Enviado' as const }, { estado: 'Entregado' as const }]

  it('cuenta cada etapa', () => {
    expect(contarPorEtapa(lista)).toEqual({ porPreparar: 2, listo: 1, enCamino: 1, entregado: 1, cancelado: 0 })
  })

  it('filtra por etapa y «Todos» deja todo', () => {
    expect(filtrarPorEtapa(lista, 'porPreparar')).toHaveLength(2)
    expect(filtrarPorEtapa(lista, 'listo')).toHaveLength(1)
    expect(filtrarPorEtapa(lista, 'Todos')).toHaveLength(5)
  })
})

const llamadas: InternalAxiosRequestConfig[] = []
const servidor: AxiosAdapter = (config) => {
  llamadas.push(config)
  return Promise.resolve({ status: 200, statusText: '', data: { success: true, data: null }, headers: {}, config })
}
afterEach(() => { delete api.defaults.adapter; llamadas.length = 0 })

describe('ejecutarPaso: cada botón usa el endpoint que ya existía', () => {
  const estadoEnviado = () => JSON.parse(String(llamadas[0].data)).estado

  it('preparar en retiro → LISTO_RETIRO; en domicilio → PREPARANDO', async () => {
    api.defaults.adapter = servidor
    await ejecutarPaso('preparar', { id: '7', retiroEnTienda: true }, null)
    expect(llamadas[0].url).toBe('/pedidos/7/estado')
    expect(estadoEnviado()).toBe('LISTO_RETIRO')
    llamadas.length = 0
    await ejecutarPaso('preparar', { id: '7' }, null)
    expect(estadoEnviado()).toBe('PREPARANDO')
  })

  it('retirado → ENTREGADO por el estado (registra el cobro si era efectivo)', async () => {
    api.defaults.adapter = servidor
    await ejecutarPaso('retirado', { id: '7' }, null)
    expect(llamadas[0].url).toBe('/pedidos/7/estado')
    expect(estadoEnviado()).toBe('ENTREGADO')
  })

  it('salir → ENVIADO', async () => {
    api.defaults.adapter = servidor
    await ejecutarPaso('salir', { id: '7' }, null)
    expect(estadoEnviado()).toBe('ENVIADO')
  })

  it('entregado del negocio → POST marcar-entregado', async () => {
    api.defaults.adapter = servidor
    await ejecutarPaso('entregadoNegocio', { id: '7' }, null)
    expect(llamadas[0].method).toBe('post')
    expect(llamadas[0].url).toBe('/pedidos/7/marcar-entregado')
  })

  it('Correos con guía → PUT guía; sin guía → ENVIADO', async () => {
    api.defaults.adapter = servidor
    await ejecutarPaso('correos', { id: '7' }, 'RR1CR')
    expect(llamadas[0].url).toBe('/pedidos/7/guia')
    llamadas.length = 0
    await ejecutarPaso('correos', { id: '7' }, null)
    expect(llamadas[0].url).toBe('/pedidos/7/estado')
    expect(estadoEnviado()).toBe('ENVIADO')
  })
})

describe('PasoSiguientePedido (primer pintado)', () => {
  const pintar = (pedido: PedidoParaPasos, href?: string) =>
    renderToStaticMarkup(createElement(MemoryRouter, null, createElement(PasoSiguientePedido, { pedido: { ...pedido, id: '12' }, onHecho: () => {}, hrefHotclick: href })))

  it('muestra un solo botón lleno con el siguiente paso, sin pantalla de confirmar', () => {
    const html = pintar(retiro())
    expect(html).toContain('Ya lo preparé')
    expect(html.match(/<button/g)).toHaveLength(2) // principal + «Saltar pasos»
    expect(html).toContain('Saltar pasos: El cliente lo retiró')
  })

  it('Correos listo: campo de guía con id propio y botón «Ya lo llevé a Correos»', () => {
    const html = pintar(correos({ estadoBackend: 'PREPARANDO' }))
    expect(html).toContain('id="guia-correos-12"')
    expect(html).toContain('Ya lo llevé a Correos')
  })

  it('Correos en camino: dice que avanza solo y no tiene botón', () => {
    const html = pintar(correos({ estado: 'Enviado' }))
    expect(html).toContain('avanza solo con el rastreo')
    expect(html).not.toContain('<button')
  })

  it('esperando pago no pinta nada', () => {
    expect(pintar({ estado: 'Esperando pago' })).toBe('')
  })

  it('ofrece «Pedir que HotClick lo lleve» solo si hay enlace', () => {
    expect(pintar(correos(), '/negocio/recoleccion?pedido=12')).toContain('Pedir que HotClick lo lleve')
    expect(pintar(correos())).not.toContain('Pedir que HotClick lo lleve')
  })
})
