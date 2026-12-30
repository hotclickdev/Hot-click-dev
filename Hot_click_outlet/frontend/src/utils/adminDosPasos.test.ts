import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (k: string, v?: Record<string, unknown>) => (v ? `${k} ${JSON.stringify(v)}` : k),
    i18n: { language: 'es' },
  }),
}))
vi.mock('@/services/authService', () => ({ authService: {} }))

import { fechaLimite, leerAvisoDosPasos, rutaSinAccesoAlPanel, RUTA_ADMIN_DOS_PASOS } from './adminDosPasos'
import { TarjetaAvisoDosPasos } from '@/pages/plataforma/AvisoDosPasosAdmin'
import AdministrarCuentaCard from '@/pages/perfil/AdministrarCuentaCard'
import { leerCodigosRecuperacion, tieneAppActiva } from '@/pages/perfil/elevarAdmin'

const leer = (ruta: string) => readFileSync(resolve(__dirname, '..', ruta), 'utf8')

describe('2FA obligatorio para ADMIN: aviso y destino', () => {
  it('sin fecha del servidor (política apagada) no hay aviso', () => {
    expect(leerAvisoDosPasos({ enabled: false, methods: [] })).toBeNull()
    expect(leerAvisoDosPasos(null)).toBeNull()
    expect(leerAvisoDosPasos({ adminObligatorioHasta: 'mañana', adminObligatorioDias: 1 })).toBeNull()
    expect(leerAvisoDosPasos({ adminObligatorioHasta: '2027-01-10', adminObligatorioDias: -1 })).toBeNull()
  })

  it('lee la fecha y los días, incluido el último día', () => {
    expect(leerAvisoDosPasos({ adminObligatorioHasta: '2027-01-10', adminObligatorioDias: 0 }))
      .toEqual({ hasta: '2027-01-10', dias: 0 })
  })

  it('la fecha se muestra sin correrse un día', () => {
    expect(fechaLimite('2027-01-10', 'es')).toContain('10')
    expect(fechaLimite('2027-01-10', 'es')).toContain('2027')
  })

  it('solo la cuenta ADMIN en sesión de comprador va a Mi cuenta', () => {
    expect(rutaSinAccesoAlPanel('ADMIN')).toBe(RUTA_ADMIN_DOS_PASOS)
    expect(rutaSinAccesoAlPanel('NEGOCIO')).toBe('/')
    expect(rutaSinAccesoAlPanel(null)).toBe('/')
  })

  it('la tarjeta dice la fecha, los días y enlaza a la seguridad de la cuenta', () => {
    const dibujar = (dias: number) => renderToStaticMarkup(createElement(MemoryRouter, null,
      createElement(TarjetaAvisoDosPasos, { aviso: { hasta: '2027-01-10', dias } })))
    expect(dibujar(3)).toContain('/perfil?vista=seguridad')
    expect(dibujar(3)).toContain('panelPlataforma.dosPasos.dias')
    expect(dibujar(0)).toContain('panelPlataforma.dosPasos.hoy')
  })

  it('Mi cuenta explica la exigencia solo cuando corresponde', () => {
    const dibujar = (exigeDosPasos: boolean) => renderToStaticMarkup(createElement(AdministrarCuentaCard,
      { cuenta: 'ADMIN', onAdministrar: () => {}, onElevar: () => {}, exigeDosPasos }))
    expect(dibujar(true)).toContain('cuentaElevadaGoogle.exigeDosPasos')
    expect(dibujar(false)).not.toContain('cuentaElevadaGoogle.exigeDosPasos')
  })

  it('leerCodigosRecuperacion acepta la activación con y sin sesión nueva', () => {
    expect(leerCodigosRecuperacion({ methods: ['TOTP'], recoveryCodes: ['A-1', 7, 'B-2'] })).toEqual(['A-1', 'B-2'])
    expect(leerCodigosRecuperacion({ methods: ['TOTP'] })).toEqual([])
    expect(leerCodigosRecuperacion(null)).toEqual([])
  })

  it('tieneAppActiva: solo correo no cuenta; una cuenta antigua sin métodos guardados sí', () => {
    expect(tieneAppActiva({ enabled: true, totpEnabled: true, emailOtpEnabled: true })).toBe(true)
    expect(tieneAppActiva({ enabled: true, totpEnabled: false, emailOtpEnabled: true })).toBe(false)
    expect(tieneAppActiva({ enabled: true, totpEnabled: false, emailOtpEnabled: false })).toBe(true)
    expect(tieneAppActiva({ enabled: false, totpEnabled: false, emailOtpEnabled: false })).toBe(false)
    expect(tieneAppActiva(null)).toBe(false)
  })

  it('las pantallas usan estas piezas', () => {
    expect(leer('app/AdminRoleSwitch.tsx')).toContain('rutaSinAccesoAlPanel(cuentaElevada)')
    expect(leer('app/PlataformaAcceso.tsx')).toContain('rutaSinAccesoAlPanel(cuentaElevada)')
    expect(leer('pages/auth/useLoginFlow.ts')).toContain('if (data.requiere2faAdmin)')
    expect(leer('pages/plataforma/PlataformaShell.tsx')).toContain('<AvisoDosPasosAdmin />')
    expect(leer('pages/ProfilePage.tsx')).toContain('enabled={appActiva}')
  })

  it.each(['es', 'en', 'pt'])('los textos existen en %s y ya no dan por hecho que se entró con Google', (idioma) => {
    const textos = JSON.parse(leer(`i18n/locales/${idioma}.json`))
    for (const clave of ['titulo', 'texto', 'hoy', 'dias', 'boton']) {
      expect(textos.panelPlataforma.dosPasos[clave]?.trim()).toBeTruthy()
    }
    expect(textos.panelPlataforma.dosPasos.texto).toContain('{{fecha}}')
    expect(textos.panelPlataforma.dosPasos.dias).toContain('{{dias}}')
    expect(textos.cuentaElevadaGoogle.exigeDosPasos?.trim()).toBeTruthy()
    expect(textos.cuentaElevadaGoogle.elevarTexto).not.toContain('Google')
    expect(textos.cuentaElevadaGoogle.elevarSesionVencida).not.toContain('Google')
  })
})
