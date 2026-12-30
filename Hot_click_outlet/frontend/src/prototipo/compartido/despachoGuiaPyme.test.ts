import { afterEach, describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import type { AxiosAdapter, InternalAxiosRequestConfig } from 'axios'
import '@/i18n'
import api from '@/services/api'
import { ConfirmacionEnvio } from './PedidoDetallePage'
import { despacharPaqueteApi } from './pedidosVendedorApi'
import { fechaHoraPedido } from './fechaPedidoVendedor'
import type { PedidoMock } from './mock'

// H-71: el detalle compartido (PyME y Negocio Plus) solo tenía «Sí, confirmar envío» y mandaba el pedido
// a ENVIADO sin guía. El de Emprendedor tiene el campo y llama a PUT /pedidos/:id/guia.

const PEDIDO: PedidoMock = {
  id: '19', cliente: 'Cliente QA', total: 15000, estado: 'Pendiente', fecha: '2026-12-08T15:26:30.645894',
  direccion: 'San José', items: [{ nombre: 'Taza', cantidad: 1, precio: 15000 }],
}

const pintar = (guia = '') => renderToStaticMarkup(createElement(ConfirmacionEnvio, {
  pedido: PEDIDO, guia, onGuia: () => {}, errorMarca: null, marcando: false, onConfirmar: () => {}, onCancelar: () => {},
}))

const llamadas: InternalAxiosRequestConfig[] = []
const servidor: AxiosAdapter = (config) => {
  llamadas.push(config)
  return Promise.resolve({ status: 200, statusText: '', data: { success: true, data: null }, headers: {}, config })
}
afterEach(() => { delete api.defaults.adapter; llamadas.length = 0 })

describe('Detalle compartido (PyME / Plus): paso de confirmar envío con guía de Correos', () => {
  it('ofrece el campo del número de guía, con su etiqueta y su ayuda', () => {
    const html = pintar()
    expect(html).toContain('id="guia-correos"')
    expect(html).toContain('Número de guía de Correos CR')
    expect(html).toContain('El cliente recibe un correo con el seguimiento')
    expect(html).toContain('for="guia-correos"')
  })

  it('conserva la pregunta y los botones de siempre', () => {
    const html = pintar()
    expect(html).toContain('¿Confirmás que ya enviaste este pedido?')
    expect(html).toContain('Sí, confirmar envío')
    expect(html).toContain('Cancelar')
  })

  it('con la guía vacía explica el beneficio sin tono de advertencia; con guía la nota desaparece', () => {
    expect(pintar('')).toContain('Con la guía, tu cliente puede seguir el paquete (opcional).')
    expect(pintar('   ')).toContain('Con la guía, tu cliente puede seguir el paquete (opcional).')
    expect(pintar('RR123456789CR')).not.toContain('Con la guía, tu cliente puede seguir')
    expect(pintar('')).not.toContain('Sin guía')
  })

  it('si el negocio entrega con su propia gente no se pide guía de Correos', () => {
    const html = renderToStaticMarkup(createElement(ConfirmacionEnvio, {
      pedido: { ...PEDIDO, entregaPropia: true }, guia: '', onGuia: () => {}, errorMarca: null, marcando: false, onConfirmar: () => {}, onCancelar: () => {},
    }))
    expect(html).not.toContain('id="guia-correos"')
    expect(html).toContain('Sí, confirmar envío')
  })

  it('muestra la guía escrita', () => {
    expect(pintar('RR123456789CR')).toContain('value="RR123456789CR"')
  })
})

describe('despacharPaqueteApi: elige entre guía y cambio de estado', () => {
  it('con guía llama a PUT /pedidos/:id/guia con el número', async () => {
    api.defaults.adapter = servidor
    await despacharPaqueteApi('19', 'RR123456789CR')
    expect(llamadas).toHaveLength(1)
    expect(llamadas[0].method).toBe('put')
    expect(llamadas[0].url).toBe('/pedidos/19/guia')
    expect(JSON.parse(String(llamadas[0].data))).toEqual({ numeroGuia: 'RR123456789CR' })
  })

  it('sin guía solo cambia el estado a ENVIADO (como antes)', async () => {
    api.defaults.adapter = servidor
    await despacharPaqueteApi('19', null)
    expect(llamadas).toHaveLength(1)
    expect(llamadas[0].url).toBe('/pedidos/19/estado')
    expect(JSON.parse(String(llamadas[0].data)).estado).toBe('ENVIADO')
  })

  it.each(['', '   '])('una guía vacía o solo con espacios («%s») cuenta como sin guía', async (guia) => {
    api.defaults.adapter = servidor
    await despacharPaqueteApi('19', guia)
    expect(llamadas).toHaveLength(1)
    expect(llamadas[0].url).toBe('/pedidos/19/estado')
  })

  it('recorta los espacios de la guía antes de mandarla', async () => {
    api.defaults.adapter = servidor
    await despacharPaqueteApi('19', '  RR1CR ')
    expect(JSON.parse(String(llamadas[0].data))).toEqual({ numeroGuia: 'RR1CR' })
  })
})

describe('H-72: la fecha del pedido se muestra legible', () => {
  it('la fecha cruda con microsegundos sale formateada, sin «T» ni fracciones', () => {
    const texto = fechaHoraPedido('2026-12-08T15:26:30.645894')
    expect(texto).toMatch(/^8 dic\.? 2026/)
    expect(texto).toMatch(/0?3:26/)
    expect(texto).not.toContain('T15')
    expect(texto).not.toContain('645894')
  })

  it('sin fecha o con una fecha ilegible muestra «—»', () => {
    expect(fechaHoraPedido('')).toBe('—')
    expect(fechaHoraPedido(null)).toBe('—')
    expect(fechaHoraPedido(undefined)).toBe('—')
    expect(fechaHoraPedido('no es fecha')).toBe('—')
  })
})
