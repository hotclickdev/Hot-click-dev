import { describe, expect, it } from 'vitest'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import { ROL_CONFIG, ROLES_ASIGNABLES, claveRolEquipo } from './equipoHelpers'
import { validarPasoInvitarEquipo } from '@/prototipo/pyme/equipoPasos'

type Locale = Record<string, unknown>

function leer(locale: Locale, clave: string): unknown {
  return clave.split('.').reduce<unknown>((o, k) => (o as Record<string, unknown> | undefined)?.[k], locale)
}

describe('Equipo: Dueño + Empleado (asistente «Invitar»)', () => {
  it('al invitar solo se ofrece Empleado y «Solo caja»', () => {
    expect(ROLES_ASIGNABLES).toEqual(['EDITOR', 'CAJERO'])
  })

  it('ya no hay «Acceso completo» para el ADMIN de equipo y el EDITOR se llama Empleado', () => {
    expect(Object.values(ROL_CONFIG).map((r) => r.desc)).not.toContain('Acceso completo')
    expect(ROL_CONFIG.EDITOR.label).toBe('Empleado')
    expect(ROL_CONFIG.CAJERO.label).toContain('solo caja')
  })

  it('cada rol tiene etiqueta y descripción en es, en y pt', () => {
    for (const rol of Object.keys(ROL_CONFIG)) {
      for (const campo of ['label', 'desc'] as const) {
        for (const [nombre, locale] of [['es', es], ['en', en], ['pt', pt]] as const) {
          expect(typeof leer(locale as Locale, claveRolEquipo(rol, campo)), `${nombre} ${rol}.${campo}`).toBe('string')
        }
      }
    }
  })

  it('el paso «rol» rechaza LECTOR y ADMIN (ocultos) y acepta Empleado y Solo caja', () => {
    const base = { nombre: 'PRUEBA QA-B', correo: 'qa-b@example.com', telefono: '' }
    const pasoRol = 2
    expect(validarPasoInvitarEquipo(pasoRol, { ...base, rolEnEmpresa: 'EDITOR' })).toBeNull()
    expect(validarPasoInvitarEquipo(pasoRol, { ...base, rolEnEmpresa: 'CAJERO' })).toBeNull()
    expect(validarPasoInvitarEquipo(pasoRol, { ...base, rolEnEmpresa: 'LECTOR' })).not.toBeNull()
    expect(validarPasoInvitarEquipo(pasoRol, { ...base, rolEnEmpresa: 'ADMIN' })).not.toBeNull()
  })
})
