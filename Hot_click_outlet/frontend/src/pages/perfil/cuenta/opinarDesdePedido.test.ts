import { describe, expect, it } from 'vitest'
import { productoPendienteEnFoco, rutaOpinar, type ProductoPorOpinar } from './cuentaHelpers'

/** QA C-005: «Opinar» desde un pedido abría la lista con otro producto expandido. */
const pendientes: ProductoPorOpinar[] = [
  { productoId: 1, nombre: 'Bolso de tela', pedidoId: 10 },
  { productoId: 2, nombre: 'Producto pyme 1', pedidoId: 20 },
  { productoId: 3, nombre: 'Otro del mismo pedido', pedidoId: 20 },
]

describe('Opinar desde un pedido', () => {
  it('la ruta lleva el pedido en la URL', () => {
    expect(rutaOpinar({ pedidoId: 20 })).toBe('/perfil?vista=opiniones&pedido=20')
    expect(rutaOpinar({ productoId: 3, pedidoId: 20 })).toBe('/perfil?vista=opiniones&pedido=20&producto=3')
    expect(rutaOpinar()).toBe('/perfil?vista=opiniones')
  })
  it('abre el producto de ese pedido y no el primero de la lista', () => {
    expect(productoPendienteEnFoco(pendientes, { pedidoId: '20' })?.productoId).toBe(2)
  })
  it('un producto indicado gana sobre el pedido', () => {
    expect(productoPendienteEnFoco(pendientes, { pedidoId: '20', productoId: '3' })?.productoId).toBe(3)
  })
  it('sin foco o sin coincidencia cae al primero pendiente', () => {
    expect(productoPendienteEnFoco(pendientes, {})?.productoId).toBe(1)
    expect(productoPendienteEnFoco(pendientes, { pedidoId: '99' })?.productoId).toBe(1)
    expect(productoPendienteEnFoco([], { pedidoId: '20' })).toBeUndefined()
  })
})
