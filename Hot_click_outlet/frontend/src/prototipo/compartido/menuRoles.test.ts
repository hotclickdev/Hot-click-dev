import { describe, expect, it } from 'vitest'
import { puedeSegmento } from '@/utils/capacidades'
import { accionesVisibles } from './menuRoles'

// Lo que manda el servidor (CapacidadesEquipo): el menú se filtra por capacidad, no por rol.
const seg = (capacidades: readonly string[] | null) => (s: string) => puedeSegmento(capacidades, s)
const PEDIDOS = ['pedidos']
const CAJA = ['pos']
const EMPLEADO = ['pos', 'pedidos', 'productos', 'stock', 'clientes', 'editar']

const titulos = (esPlus: boolean, capacidades: readonly string[] | null) =>
  accionesVisibles(esPlus, seg(capacidades)).map((a) => a.titulo)

describe('MenuPage: acciones del menú por capacidad', () => {
  it('dueño (capacidades null) ve lo mismo que antes, sucursales incluida en Plus', () => {
    expect(titulos(true, null)).toEqual([
      'PRODUCTOS SUBIDOS', 'ENCARGOS', 'HOTCLICK LO LLEVA', 'MIS SUCURSALES', 'VER REPORTES', 'OPCIONES',
    ])
    expect(titulos(false, null)).toEqual([
      'PRODUCTOS SUBIDOS', 'ENCARGOS', 'HOTCLICK LO LLEVA', 'VER REPORTES', 'OPCIONES',
    ])
  })

  it('dueño con capacidades explícitas (sucursales) también las ve en Plus', () => {
    expect(titulos(true, [...EMPLEADO, 'sucursales'])).toContain('MIS SUCURSALES')
  })

  it('empleado de pedidos: no ve Caja, Productos ni Sucursales', () => {
    const visibles = accionesVisibles(true, seg(PEDIDOS)).map((a) => a.segmento)
    expect(visibles).not.toContain('productos')
    expect(visibles).not.toContain('sucursales')
    expect(visibles).not.toContain('reportes')
    expect(visibles).toEqual(['encargos', 'recoleccion', 'opciones'])
    expect(puedeSegmento(PEDIDOS, 'pos')).toBe(false)
    expect(puedeSegmento(PEDIDOS, 'pedidos')).toBe(true)
  })

  it('empleado de caja: ve la caja y no ve Pedidos, Productos ni Sucursales', () => {
    expect(puedeSegmento(CAJA, 'pos')).toBe(true)
    expect(puedeSegmento(CAJA, 'pedidos')).toBe(false)
    expect(accionesVisibles(true, seg(CAJA)).map((a) => a.segmento)).toEqual(['opciones'])
  })

  it('empleado con stock (bodegas) no ve Sucursales: la capacidad es otra', () => {
    expect(puedeSegmento(EMPLEADO, 'bodegas')).toBe(true)
    expect(accionesVisibles(true, seg(EMPLEADO)).map((a) => a.segmento)).not.toContain('sucursales')
  })

  it('en PYME no hay Sucursales ni para el dueño', () => {
    expect(titulos(false, null)).not.toContain('MIS SUCURSALES')
  })
})
