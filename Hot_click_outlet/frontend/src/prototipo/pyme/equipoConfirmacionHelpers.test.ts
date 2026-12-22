import { describe, expect, it } from 'vitest'
import {
  cupoEquipo,
  equipoSinEmpleados,
  esMiembroVisibleEnLista,
  esVistaDeCompaneros,
  miembrosQueOcupanCupo,
  fechaVencimientoInvitacion,
  nombreVisibleMiembro,
  puedeCambiarRolMiembro,
  puedeQuitarMiembro,
  rolesParaCambiar,
} from './equipoConfirmacionHelpers'

describe('equipoConfirmacionHelpers', () => {
  it('nombreVisibleMiembro prioriza nombre, luego correo', () => {
    expect(nombreVisibleMiembro({ nombre: ' Ana ', correo: 'a@b.com' })).toBe('Ana')
    expect(nombreVisibleMiembro({ correo: ' a@b.com ' })).toBe('a@b.com')
    expect(nombreVisibleMiembro({})).toBe('Miembro')
  })

  it('puedeQuitarMiembro bloquea al propietario', () => {
    expect(puedeQuitarMiembro({ rolEnEmpresa: 'PROPIETARIO' })).toBe(false)
    expect(puedeQuitarMiembro({ rolEnEmpresa: 'EDITOR' })).toBe(true)
    expect(puedeQuitarMiembro({})).toBe(true)
  })

  it('esMiembroVisibleEnLista solo activos y pendientes', () => {
    expect(esMiembroVisibleEnLista({ estado: 1 })).toBe(true)
    expect(esMiembroVisibleEnLista({ estado: 5 })).toBe(true)
    expect(esMiembroVisibleEnLista({ estado: 2 })).toBe(false)
    expect(esMiembroVisibleEnLista({})).toBe(false)
  })

  it('R-020: puedeCambiarRolMiembro excluye al propietario', () => {
    expect(puedeCambiarRolMiembro({ rolEnEmpresa: 'PROPIETARIO' })).toBe(false)
    expect(puedeCambiarRolMiembro({ rolEnEmpresa: 'LECTOR' })).toBe(true)
  })

  it('R-020: rolesParaCambiar ofrece los asignables y conserva el rol actual si es otro', () => {
    expect(rolesParaCambiar('EDITOR')).toEqual(['EDITOR', 'CAJERO'])
    expect(rolesParaCambiar('LECTOR')).toEqual(['EDITOR', 'CAJERO', 'LECTOR'])
    expect(rolesParaCambiar('PROPIETARIO')).toEqual(['EDITOR', 'CAJERO'])
    expect(rolesParaCambiar(undefined)).toEqual(['EDITOR', 'CAJERO'])
  })

  it('R-019: fechaVencimientoInvitacion da una fecha legible o vacío', () => {
    expect(fechaVencimientoInvitacion('2026-12-25T10:00:00')).toMatch(/25.*2026/)
    expect(fechaVencimientoInvitacion('no es fecha')).toBe('')
    expect(fechaVencimientoInvitacion(undefined)).toBe('')
  })

  it('esVistaDeCompaneros: filas sin id; con id o sin filas es la pantalla de gestión', () => {
    expect(esVistaDeCompaneros([{}, {}])).toBe(true)
    expect(esVistaDeCompaneros([{ id: 1 }, { id: 2 }])).toBe(false)
    expect(esVistaDeCompaneros([])).toBe(false)
  })

  it('miembrosQueOcupanCupo cuenta solo a las personas activas', () => {
    expect(miembrosQueOcupanCupo([{ estado: 1 }, { estado: 2 }, { estado: 5 }, {}])).toBe(1)
  })

  it('cupoEquipo cuenta al dueño y las pendientes, como el servidor', () => {
    expect(cupoEquipo(1, 0, 2)).toEqual({ usados: 1, max: 2, lleno: false })
    expect(cupoEquipo(1, 1, 2)).toEqual({ usados: 2, max: 2, lleno: true })
    expect(cupoEquipo(6, 0, 5)?.lleno).toBe(true)
  })

  it('cupoEquipo no inventa un tope: sin límite (-1) o plan desconocido', () => {
    expect(cupoEquipo(40, 3, -1)).toBeNull()
    expect(cupoEquipo(1, 0, null)).toBeNull()
  })

  it('equipoSinEmpleados solo si está el dueño solo y sin invitaciones', () => {
    expect(equipoSinEmpleados([{ rolEnEmpresa: 'PROPIETARIO' }], 0)).toBe(true)
    expect(equipoSinEmpleados([], 0)).toBe(true)
    expect(equipoSinEmpleados([{ rolEnEmpresa: 'PROPIETARIO' }], 1)).toBe(false)
    expect(equipoSinEmpleados([{ rolEnEmpresa: 'PROPIETARIO' }, { rolEnEmpresa: 'CAJERO' }], 0)).toBe(false)
  })
})
