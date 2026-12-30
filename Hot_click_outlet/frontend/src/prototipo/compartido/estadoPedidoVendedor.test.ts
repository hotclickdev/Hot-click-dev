import { describe, expect, it } from 'vitest'
import {
  ESTADOS_SIN_VENTA,
  entregaEnTienda,
  esEntregaPropia,
  esRetiroEnTienda,
  estadoPedidoVendedor,
  mensajeErrorDespacho,
  pagaAlRetirar,
  puedeDespachar,
  puedeMarcarEntregado,
} from './estadoPedidoVendedor'
import { aPedidoEmprendedor } from './pedidosVendedorApi'
import type { Pedido } from '@/types/pedido'

describe('estadoPedidoVendedor (BUG-02)', () => {
  it.each(['PENDIENTE', 'PENDIENTE_COMPROBANTE', 'PENDIENTE_APROBACION', 'pendiente_comprobante', '', undefined, null])(
    '%s → Esperando pago (sin pago confirmado, no se despacha)',
    (estado) => {
      const visible = estadoPedidoVendedor(estado)
      expect(visible).toBe('Esperando pago')
      expect(puedeDespachar(visible)).toBe(false)
    },
  )

  it.each(['PAGADO', 'EN_PREPARACION', 'LISTO_RETIRO', 'CONFIRMADO', 'PREPARANDO'])(
    '%s → Pendiente (pago confirmado, por despachar)',
    (estado) => {
      const visible = estadoPedidoVendedor(estado)
      expect(visible).toBe('Pendiente')
      expect(puedeDespachar(visible)).toBe(true)
    },
  )

  it('enviado, entregado, completado y cancelado no se despachan', () => {
    expect(estadoPedidoVendedor('ENVIADO')).toBe('Enviado')
    expect(estadoPedidoVendedor('ENTREGADO')).toBe('Entregado')
    expect(estadoPedidoVendedor('COMPLETADO')).toBe('Entregado')
    expect(estadoPedidoVendedor('CANCELADO')).toBe('Cancelado')
    for (const e of ['ENVIADO', 'ENTREGADO', 'COMPLETADO', 'CANCELADO']) {
      expect(puedeDespachar(estadoPedidoVendedor(e))).toBe(false)
    }
  })

  it('los reportes excluyen los mismos pedidos que antes (sin pago, por despachar y cancelados)', () => {
    expect([...ESTADOS_SIN_VENTA].sort((a, b) => a.localeCompare(b))).toEqual(['Cancelado', 'Esperando pago', 'Pendiente'])
  })

  it('aPedidoEmprendedor usa el estado del listado del vendedor', () => {
    const sinpe = { id: 4, estado: 'PENDIENTE_COMPROBANTE', items: [] } as unknown as Pedido
    const pagado = { id: 5, estadoPedido: 'PAGADO', items: [] } as unknown as Pedido
    expect(aPedidoEmprendedor(sinpe).estado).toBe('Esperando pago')
    expect(aPedidoEmprendedor(pagado).estado).toBe('Pendiente')
  })
})

describe('mensajeErrorDespacho', () => {
  const generico = 'No se pudo marcar el pedido como enviado.'

  it('409: muestra el motivo del backend', () => {
    const err = {
      response: {
        status: 409,
        data: { message: 'El pago de este pedido todavía no está confirmado. Podés despacharlo cuando se confirme el pago.' },
      },
    }
    expect(mensajeErrorDespacho(err, generico)).toBe(
      'El pago de este pedido todavía no está confirmado. Podés despacharlo cuando se confirme el pago.',
    )
  })

  it('otros errores: genérico (sin texto crudo)', () => {
    expect(mensajeErrorDespacho({ response: { status: 400, data: { message: 'NullPointerException' } } }, generico)).toBe(generico)
    expect(mensajeErrorDespacho({ response: { status: 409, data: {} } }, generico)).toBe(generico)
    expect(mensajeErrorDespacho(new Error('Network Error'), generico)).toBe(generico)
    expect(mensajeErrorDespacho(undefined, generico)).toBe(generico)
  })
})

describe('efectivo con retiro (paga al retirar)', () => {
  it('EFECTIVO + RETIRO_EN_TIENDA en PENDIENTE_COMPROBANTE no es "Esperando pago" y se puede entregar', () => {
    const datos = { metodoPago: 'efectivo', metodoEnvio: 'RETIRO_EN_TIENDA' }
    expect(pagaAlRetirar('PENDIENTE_COMPROBANTE', datos)).toBe(true)
    const visible = estadoPedidoVendedor('PENDIENTE_COMPROBANTE', datos)
    expect(visible).toBe('Pendiente')
    expect(puedeDespachar(visible)).toBe(true)
  })

  it.each([
    ['EFECTIVO', 'ENVIO_A_DOMICILIO', 'PENDIENTE_COMPROBANTE'],
    ['SINPE', 'RETIRO_EN_TIENDA', 'PENDIENTE_COMPROBANTE'],
    ['ONVO', 'RETIRO_EN_TIENDA', 'PENDIENTE'],
    ['EFECTIVO', 'RETIRO_EN_TIENDA', 'PENDIENTE'],
  ])('%s + %s en %s sigue en "Esperando pago"', (metodoPago, metodoEnvio, estado) => {
    expect(pagaAlRetirar(estado, { metodoPago, metodoEnvio })).toBe(false)
    expect(estadoPedidoVendedor(estado, { metodoPago, metodoEnvio })).toBe('Esperando pago')
  })

  it('aPedidoEmprendedor marca pagaAlRetirar solo para efectivo con retiro', () => {
    const base = { id: 7, estadoPedido: 'PENDIENTE_COMPROBANTE', totalPedido: 1000 } as Pedido
    const retiro = aPedidoEmprendedor({ ...base, metodoPago: 'EFECTIVO', metodoEnvio: 'RETIRO_EN_TIENDA' } as Pedido)
    expect(retiro.estado).toBe('Pendiente')
    expect(retiro.pagaAlRetirar).toBe(true)
    const envio = aPedidoEmprendedor({ ...base, metodoPago: 'EFECTIVO', metodoEnvio: 'ENVIO_A_DOMICILIO' } as Pedido)
    expect(envio.estado).toBe('Esperando pago')
    expect(envio.pagaAlRetirar).toBe(false)
  })
})

describe('retiro en tienda: «Pedido recibido por el cliente»', () => {
  const base = { id: 8, totalPedido: 1000, items: [] } as unknown as Pedido

  it.each(['PAGADO', 'EN_PREPARACION', 'LISTO_RETIRO'])('pagado con tarjeta + retiro en %s se entrega, no se despacha', (estado) => {
    const p = aPedidoEmprendedor({ ...base, estadoPedido: estado, metodoPago: 'ONVO', metodoEnvio: 'retiro_en_tienda' } as Pedido)
    expect(p.retiroEnTienda).toBe(true)
    expect(entregaEnTienda(p.estado, p)).toBe(true)
  })

  it('efectivo al retirar también se entrega en tienda', () => {
    const p = aPedidoEmprendedor({ ...base, estadoPedido: 'PENDIENTE_COMPROBANTE', metodoPago: 'EFECTIVO', metodoEnvio: 'RETIRO_EN_TIENDA' } as Pedido)
    expect(entregaEnTienda(p.estado, p)).toBe(true)
  })

  it.each(['RETIRO', 'retiro'])('R-004: metodoEnvio «%s» (pedido manual o de tienda propia) también se entrega, sin guía de Correos', (metodoEnvio) => {
    const p = aPedidoEmprendedor({ ...base, estadoPedido: 'PAGADO', metodoPago: 'EFECTIVO', metodoEnvio } as Pedido)
    expect(esRetiroEnTienda({ metodoEnvio })).toBe(true)
    expect(p.retiroEnTienda).toBe(true)
    expect(entregaEnTienda(p.estado, p)).toBe(true)
  })

  it('envío a domicilio sigue despachándose', () => {
    const p = aPedidoEmprendedor({ ...base, estadoPedido: 'PAGADO', metodoPago: 'ONVO', metodoEnvio: 'ENVIO_A_DOMICILIO' } as Pedido)
    expect(esRetiroEnTienda({ metodoEnvio: 'ENVIO_A_DOMICILIO' })).toBe(false)
    expect(entregaEnTienda(p.estado, p)).toBe(false)
  })

  it.each(['PENDIENTE', 'ENTREGADO', 'CANCELADO'])('retiro en %s no ofrece el botón', (estado) => {
    const p = aPedidoEmprendedor({ ...base, estadoPedido: estado, metodoPago: 'ONVO', metodoEnvio: 'RETIRO_EN_TIENDA' } as Pedido)
    expect(entregaEnTienda(p.estado, p)).toBe(false)
  })
})

describe('NP-18 controles de estado del vendedor', () => {
  it('solo se cancela lo que espera pago', async () => {
    const { puedeCancelar } = await import('./estadoPedidoVendedor')
    expect(puedeCancelar('Esperando pago')).toBe(true)
    expect(puedeCancelar('Pendiente')).toBe(false)
    expect(puedeCancelar('Enviado')).toBe(false)
  })

  it('confirmar pago solo en pedidos de tienda propia sin pasarela', async () => {
    const { confirmaPagoManual } = await import('./estadoPedidoVendedor')
    expect(confirmaPagoManual('Esperando pago', { metodoPago: 'SINPE_MOVIL', metodoEnvio: 'DOMICILIO' })).toBe(true)
    expect(confirmaPagoManual('Esperando pago', { metodoPago: 'ONVO', metodoEnvio: 'ENVIO_NORMAL_GAM' })).toBe(false)
    expect(confirmaPagoManual('Pendiente', { metodoPago: 'SINPE_MOVIL', metodoEnvio: 'RETIRO' })).toBe(false)
  })
})

describe('NP-18 contacto del cliente', () => {
  it('«—» y vacío cuentan como sin dato', async () => {
    const { contacto } = await import('./pedidosVendedorApi')
    expect(contacto('00000004')).toBe('00000004')
    expect(contacto('—')).toBeUndefined()
    expect(contacto('')).toBeUndefined()
  })
})

describe('R-002 «Marcar como entregado» del negocio', () => {
  const estadosOk = ['PAGADO', 'CONFIRMADO', 'PREPARANDO', 'EN_PREPARACION', 'LISTO_RETIRO', 'ENVIADO']

  it.each(estadosOk)('retiro en tienda desde %s: visible', (estadoBackend) => {
    expect(puedeMarcarEntregado({ estadoBackend, retiroEnTienda: true })).toBe(true)
  })

  it('entrega propia desde ENVIADO o PAGADO: visible', () => {
    expect(puedeMarcarEntregado({ estadoBackend: 'ENVIADO', entregaPropia: true })).toBe(true)
    expect(puedeMarcarEntregado({ estadoBackend: 'pagado', entregaPropia: true })).toBe(true)
  })

  it('Correos, encomienda o domicilio de la plataforma: oculto, aunque esté enviado', () => {
    for (const metodoEnvio of ['ENVIO_NORMAL_GAM', 'ENVIO_RAPIDO', 'ENCOMIENDA_PROPIA', 'ENVIO_A_DOMICILIO', 'DOMICILIO', undefined]) {
      const datos = { metodoEnvio }
      expect(puedeMarcarEntregado({ estadoBackend: 'ENVIADO', retiroEnTienda: esRetiroEnTienda(datos), entregaPropia: esEntregaPropia(datos) })).toBe(false)
    }
  })

  it('ya entregado, completado, cancelado o sin pago: oculto', () => {
    for (const estadoBackend of ['ENTREGADO', 'COMPLETADO', 'CANCELADO', 'PENDIENTE', 'PENDIENTE_COMPROBANTE', 'PENDIENTE_APROBACION', undefined, '']) {
      expect(puedeMarcarEntregado({ estadoBackend, retiroEnTienda: true })).toBe(false)
    }
  })

  it('esEntregaPropia reconoce solo ENVIO_PROPIO_NEGOCIO (sin importar mayúsculas)', () => {
    expect(esEntregaPropia({ metodoEnvio: 'envio_propio_negocio' })).toBe(true)
    expect(esEntregaPropia({ metodoEnvio: 'RETIRO' })).toBe(false)
    expect(esEntregaPropia()).toBe(false)
  })

  it('aPedidoEmprendedor expone entregaPropia y retiroEnTienda', () => {
    const propio = aPedidoEmprendedor({ id: 1, estadoPedido: 'ENVIADO', metodoEnvio: 'ENVIO_PROPIO_NEGOCIO' } as unknown as Pedido)
    expect(propio.entregaPropia).toBe(true)
    expect(propio.retiroEnTienda).toBe(false)
    const retiro = aPedidoEmprendedor({ id: 2, estadoPedido: 'PAGADO', metodoEnvio: 'RETIRO' } as unknown as Pedido)
    expect(retiro.entregaPropia).toBe(false)
    expect(retiro.retiroEnTienda).toBe(true)
  })
})
