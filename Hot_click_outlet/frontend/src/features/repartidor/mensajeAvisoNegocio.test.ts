import { describe, expect, it } from 'vitest'
import { mensajeAvisoNegocio, urlAvisoNegocio, type AvisoNegocio } from './mensajeAvisoNegocio'

/** Un pedido con dos negocios llega del servidor como dos avisos, uno por negocio. */
const tiendaA: AvisoNegocio = {
  negocioId: 1,
  nombre: 'Tienda A',
  telefono: '0000-0001',
  pedidos: [{
    pedidoId: 10, numeroPedido: 'HC-10', direccion: 'San Pedro, Montes de Oca', metodoPago: 'EFECTIVO', cobrar: 12500,
    productos: [{ nombre: 'Camisa azul', cantidad: 2 }],
  }],
}
const tiendaB: AvisoNegocio = {
  negocioId: 2,
  nombre: 'Tienda B',
  telefono: '0000-0002',
  pedidos: [{
    pedidoId: 10, numeroPedido: 'HC-10', direccion: 'San Pedro, Montes de Oca', metodoPago: 'EFECTIVO', cobrar: 4000,
    productos: [{ nombre: 'Gorra roja', cantidad: 1 }],
  }],
}

describe('mensajeAvisoNegocio', () => {
  it('nunca incluye productos ni montos de otro negocio del mismo pedido', () => {
    const a = mensajeAvisoNegocio(tiendaA)
    const b = mensajeAvisoNegocio(tiendaB)
    expect(a).toContain('2 x Camisa azul')
    expect(a).not.toContain('Gorra roja')
    expect(a).not.toContain('Tienda B')
    expect(a).not.toMatch(/4[.,\s ]?000/)
    expect(b).toContain('1 x Gorra roja')
    expect(b).not.toContain('Camisa azul')
    expect(b).not.toContain('Tienda A')
    expect(b).not.toMatch(/12[.,\s ]?500/)
  })

  it('lleva el número de pedido y la dirección de entrega', () => {
    const a = mensajeAvisoNegocio(tiendaA)
    expect(a).toContain('#HC-10')
    expect(a).toContain('San Pedro, Montes de Oca')
  })

  it('efectivo y tarjeta cambian el texto del pago', () => {
    const efectivo = mensajeAvisoNegocio(tiendaA)
    const pagado = mensajeAvisoNegocio({ ...tiendaA, pedidos: [{ ...tiendaA.pedidos[0], metodoPago: 'PAGADO', cobrar: 0 }] })
    expect(efectivo).toContain('el repartidor cobra al entregar ₡12')
    expect(efectivo).not.toContain('ya está pagado')
    expect(pagado).toContain('ya está pagado')
    expect(pagado).not.toContain('cobra al entregar')
    expect(pagado).not.toContain('₡')
  })

  it('efectivo sin monto no promete un cobro', () => {
    const texto = mensajeAvisoNegocio({ ...tiendaA, pedidos: [{ ...tiendaA.pedidos[0], cobrar: 0 }] })
    expect(texto).not.toContain('cobra al entregar')
  })
})

describe('urlAvisoNegocio', () => {
  it('arma wa.me con el número del negocio y el texto codificado que se decodifica igual', () => {
    const url = urlAvisoNegocio({ ...tiendaA, nombre: 'Café & Té #1' })
    expect(url).not.toBeNull()
    const u = new URL(url as string)
    expect(u.origin).toBe('https://wa.me')
    expect(u.pathname).toBe('/50600000001')
    expect(url).toContain('%26') // & del nombre codificado, no corta el parámetro
    expect(url).toContain('%23') // # codificado, no se vuelve fragmento
    expect(url).not.toContain(' ')
    expect(u.hash).toBe('')
    expect(u.searchParams.get('text')).toBe(mensajeAvisoNegocio({ ...tiendaA, nombre: 'Café & Té #1' }))
  })

  it('sin teléfono no hay enlace', () => {
    expect(urlAvisoNegocio({ ...tiendaA, telefono: null })).toBeNull()
    expect(urlAvisoNegocio({ ...tiendaA, telefono: '123' })).toBeNull()
  })
})
