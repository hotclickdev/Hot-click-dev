import { describe, expect, it } from 'vitest'
import { formatoTarifa, inicialDePedido, listaRecolecciones } from './recoleccionHelpers'

describe('listaRecolecciones', () => {
  it('acepta array o envelope', () => {
    expect(listaRecolecciones([{ id: 1 }])).toHaveLength(1)
    expect(listaRecolecciones({ data: [{ id: 2 }] })).toHaveLength(1)
    expect(listaRecolecciones(null)).toEqual([])
  })
})

describe('formatoTarifa', () => {
  it('pendiente si no hay monto', () => {
    expect(formatoTarifa(null)).toBe('Pendiente')
  })
})

describe('inicialDePedido', () => {
  it('llena cliente, teléfono, dirección y la nota con el número de pedido', () => {
    expect(inicialDePedido({ id: '42', cliente: ' Ana Mora ', telefono: '8888-1234', direccion: ' Barrio Amón ' })).toEqual({
      contactoEntrega: 'Ana Mora',
      telefonoEntrega: '8888-1234',
      direccionEntrega: 'Barrio Amón',
      notas: 'Pedido #42',
    })
  })

  it('sin teléfono deja el campo vacío para que el negocio lo complete', () => {
    expect(inicialDePedido({ id: '1', cliente: 'Luis', direccion: '' }).telefonoEntrega).toBe('')
  })
})
