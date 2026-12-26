import { describe, expect, it, vi } from 'vitest'
import { puedeCrearClienteCrmPos, resolverClienteVentaPos } from './clienteVentaPos'

const nuevo = { nombre: 'Ana', telefono: '88888888' }

describe('resolverClienteVentaPos', () => {
  it('la venta continúa sin cliente si crear falla con 403', async () => {
    const crear = vi.fn().mockRejectedValue({ response: { status: 403 } })
    const r = await resolverClienteVentaPos({ clienteElegidoId: null, nuevo, puedeCrear: true, crear })
    expect(r).toEqual({ clienteId: null, creado: null, fallo: true })
  })
  it('no intenta crear si el rol no puede (empleado de caja)', async () => {
    const crear = vi.fn()
    const r = await resolverClienteVentaPos({ clienteElegidoId: null, nuevo, puedeCrear: false, crear })
    expect(crear).not.toHaveBeenCalled()
    expect(r.clienteId).toBeNull()
  })
  it('usa el cliente elegido sin crear otro', async () => {
    const crear = vi.fn()
    const r = await resolverClienteVentaPos({ clienteElegidoId: 7, nuevo, puedeCrear: true, crear })
    expect(crear).not.toHaveBeenCalled()
    expect(r.clienteId).toBe(7)
  })
  it('crea el cliente para el dueño', async () => {
    const crear = vi.fn().mockResolvedValue({ id: 9, nombre: 'Ana' })
    const r = await resolverClienteVentaPos({ clienteElegidoId: null, nuevo, puedeCrear: true, crear })
    expect(r.clienteId).toBe(9)
    expect(r.creado).toEqual({ id: 9, nombre: 'Ana' })
  })
  it('sin datos nuevos no crea nada', async () => {
    const crear = vi.fn()
    await resolverClienteVentaPos({ clienteElegidoId: null, nuevo: null, puedeCrear: true, crear })
    expect(crear).not.toHaveBeenCalled()
  })
})

describe('puedeCrearClienteCrmPos', () => {
  it('solo ADMIN y EMPRENDEDOR', () => {
    expect(puedeCrearClienteCrmPos('ADMIN')).toBe(true)
    expect(puedeCrearClienteCrmPos('EMPRENDEDOR')).toBe(true)
    expect(puedeCrearClienteCrmPos('EMPLEADO')).toBe(false)
    expect(puedeCrearClienteCrmPos(null)).toBe(false)
  })
})
