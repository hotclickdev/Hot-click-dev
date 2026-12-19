import { describe, expect, it } from 'vitest'
import {
  esMiembroVisibleEnLista,
  mensajeExitoInvitacion,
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

  it('mensajeExitoInvitacion usa el nombre o un fallback', () => {
    expect(mensajeExitoInvitacion('María')).toBe(
      'María recibe un correo para aceptar la invitación. Aparece en el equipo cuando acepte; si sale del equipo, hay que volver a invitarla.',
    )
    expect(mensajeExitoInvitacion('  ')).toBe(
      'La persona recibe un correo para aceptar la invitación. Aparece en el equipo cuando acepte; si sale del equipo, hay que volver a invitarla.',
    )
    expect(mensajeExitoInvitacion(null)).toBe(
      'La persona recibe un correo para aceptar la invitación. Aparece en el equipo cuando acepte; si sale del equipo, hay que volver a invitarla.',
    )
  })
})
