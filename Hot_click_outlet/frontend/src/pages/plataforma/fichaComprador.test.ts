import { describe, expect, it } from 'vitest'
import { lineaPedido, vistaFicha } from './fichaComprador'

const filaA = { id: 7, numero: 'PED-7', fecha: '2026-12-01T09:30:00', empresaNombre: 'Café Uno', estado: 'EN_PREPARACION' }
const filaB = { id: 8, numero: 'PED-8', fecha: '2026-12-02T10:00:00', empresaNombre: 'Café Dos', estado: 'LISTO_RETIRO' }

describe('Ficha de comprador: qué mostrar', () => {
  it('al pasar del comprador A al B muestra carga y no los pedidos de A', () => {
    const cargadoA = { id: '1', estado: 'listo' as const, filas: [filaA] }
    expect(vistaFicha('2', cargadoA)).toEqual({ vista: 'carga' })
    expect(vistaFicha('1', cargadoA)).toEqual({ vista: 'lista', filas: [filaA] })
  })
  it('una respuesta que ya no corresponde no se dibuja', () => {
    const cargadoB = { id: '2', estado: 'listo' as const, filas: [filaB] }
    expect(vistaFicha('2', cargadoB)).toEqual({ vista: 'lista', filas: [filaB] })
    expect(vistaFicha('2', { id: '1', estado: 'listo', filas: [filaA] })).toEqual({ vista: 'carga' })
  })
  it('sin id en la ruta muestra el aviso de error', () => {
    expect(vistaFicha('', { id: '1', estado: 'listo', filas: [filaA] })).toEqual({ vista: 'error' })
  })
  it('si la carga falló muestra error y no filas viejas', () => {
    expect(vistaFicha('1', { id: '1', estado: 'error', filas: [] })).toEqual({ vista: 'error' })
    expect(vistaFicha('1', { id: '1', estado: 'error', filas: [filaA] })).toEqual({ vista: 'error' })
  })
  it('lista vacía muestra el aviso de sin pedidos', () => {
    expect(vistaFicha('1', { id: '1', estado: 'listo', filas: [] })).toEqual({ vista: 'vacio' })
  })
  it('mientras carga muestra carga', () => {
    expect(vistaFicha('1', { id: '1', estado: 'carga', filas: [] })).toEqual({ vista: 'carga' })
  })
})

describe('Ficha de comprador: línea del pedido', () => {
  it('estado en español y fecha legible, sin el código en MAYÚSCULAS', () => {
    const linea = lineaPedido(filaA)
    expect(linea).toContain('En preparación')
    expect(linea).toContain('Café Uno')
    expect(linea).not.toContain('EN_PREPARACION')
  })
  it('fecha vacía muestra «Sin hora»', () => {
    expect(lineaPedido({ estado: 'PAGADO' })).toContain('Sin hora')
  })
  it('fecha inválida se deja tal cual sin romper', () => {
    expect(lineaPedido({ fecha: 'ayer', estado: 'PAGADO' })).toContain('ayer')
  })
  it('estado desconocido se vuelve frase legible', () => {
    expect(lineaPedido({ estado: 'MUY_RARO' })).toContain('Muy raro')
  })
  it('pedido sin negocio dice «Negocio»', () => {
    expect(lineaPedido({ estado: 'PAGADO' })).toContain('Negocio')
  })
})
