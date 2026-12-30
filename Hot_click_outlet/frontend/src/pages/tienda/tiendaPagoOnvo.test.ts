import { describe, expect, it } from 'vitest'
import { metodoInicialTienda, payloadCheckoutTienda, proveedorTienda } from './tiendaPagoOnvo'

describe('QA5 ALTO: checkout de tienda por ONVO', () => {
  it('abre con ONVO', () => {
    expect(metodoInicialTienda()).toBe('ONVO')
  })
  it('fail-closed: sin ONVO publicado no hay proveedor', () => {
    expect(proveedorTienda('ONVO', false)).toBeNull()
    expect(proveedorTienda('ONVO', true)).toBe('ONVO')
  })
  it('SINPE con comprobante (manual) retirado: ningún otro método tiene proveedor', () => {
    for (const metodo of ['SINPE', 'SINPE_MOVIL', 'TRANSFERENCIA', 'EFECTIVO']) {
      expect(proveedorTienda(metodo, true)).toBeNull()
    }
  })
  it('arma el mismo payload de /payments/checkout', () => {
    const p = payloadCheckoutTienda({
      correoCliente: ' a@b.cr ', telefonoCliente: '00000000', direccionEntrega: 'Casa', metodoEnvio: 'DOMICILIO',
      provincia: 'San José', canton: 'Escazú', notas: '', items: [{ productoId: 1, cantidad: 2 }],
    }, 'ONVO', true)
    expect(p).toMatchObject({ provider: 'ONVO', metodoEnvio: 'ENVIO_NORMAL_GAM', guestEmail: 'a@b.cr', items: [{ productoId: 1, cantidad: 2 }] })
    const r = payloadCheckoutTienda({
      correoCliente: 'a@b.cr', telefonoCliente: '', direccionEntrega: '', metodoEnvio: 'RETIRO', notas: 'x', items: [],
    }, 'ONVO', false)
    expect(r.metodoEnvio).toBe('RETIRO_EN_TIENDA')
    expect(r.guestEmail).toBeUndefined()
  })
  it('el invitado manda el nombre que escribió; con sesión no', () => {
    const datos = {
      nombreCliente: ' Ana Mora ', correoCliente: 'a@b.cr', telefonoCliente: '', direccionEntrega: '',
      metodoEnvio: 'RETIRO', notas: '', items: [],
    }
    expect(payloadCheckoutTienda(datos, 'ONVO', true).guestName).toBe('Ana Mora')
    expect(payloadCheckoutTienda(datos, 'ONVO', false)).not.toHaveProperty('guestName')
  })
})
