import { describe, expect, it } from 'vitest'
import { avisoPanel, etiquetaEstadoPedido, textoPlazo, tonoEstadoPedido, validarSolicitud } from './facturaPedido'
import { resumenFacturaPedidos, tableroObligaciones } from '@/services/facturaPedidoService'

describe('facturaPedido', () => {
  it('valida cédula, nombre y correo como el servidor', () => {
    expect(validarSolicitud({ cedula: '1-0234-0567', nombre: 'Ana Pérez', correo: 'ana@example.com' })).toEqual({})
    expect(validarSolicitud({ cedula: '12', nombre: 'A', correo: 'x' })).toEqual({ cedula: true, nombre: true, correo: true })
  })

  it('textos del plazo sin multas ni culpas', () => {
    expect(textoPlazo(0)).toBe('Hoy vence el plazo')
    expect(textoPlazo(1)).toBe('Queda 1 día')
    expect(textoPlazo(9)).toBe('Quedan 9 días')
  })

  it('etiquetas y tonos por estado', () => {
    expect(etiquetaEstadoPedido('PENDIENTE_EMISION_HOTCLICK')).toBe('La emite HotClick')
    expect(tonoEstadoPedido('SUSPENDIDA')).toBe('alerta')
    expect(tonoEstadoPedido('CUMPLIDA')).toBe('ok')
  })

  it('aviso del panel: suspensión primero, luego pagos, luego plazos; apagado no avisa', () => {
    const base = { activo: true, suspendido: false, obligaciones: [] as Array<{ estado: string; diasRestantes: number }> }
    expect(avisoPanel({ ...base, activo: false })).toBeNull()
    expect(avisoPanel(base)).toBeNull()
    expect(avisoPanel({ ...base, suspendido: true })).toContain('en pausa')
    expect(avisoPanel({ ...base, obligaciones: [{ estado: 'VENCIDA_RECARGO_POR_PAGAR', diasRestantes: 0 }] })).toContain('pendiente')
    expect(avisoPanel({ ...base, obligaciones: [{ estado: 'SOLICITADA', diasRestantes: 4 }, { estado: 'SOLICITADA', diasRestantes: 9 }] }))
      .toBe('2 comprador(es) pidieron factura. Quedan 4 días para subir el XML.')
  })

  it('las respuestas vacías no rompen las pantallas', () => {
    expect(resumenFacturaPedidos(null)).toEqual({ activo: false, suspendido: false, obligaciones: [] })
    expect(tableroObligaciones({ data: { success: true, data: { activo: true } } }).activo).toBe(true)
    expect(tableroObligaciones(undefined).suspendidos).toEqual([])
  })
})
