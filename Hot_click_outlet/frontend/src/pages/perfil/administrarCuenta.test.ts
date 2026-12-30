import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const logout = vi.fn()
vi.mock('@/services/authService', () => ({ authService: { logout: (...a: unknown[]) => logout(...a) } }))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))

import { irAAdministrar, tituloAdministrar } from './administrarCuenta'
import AdministrarCuentaCard from './AdministrarCuentaCard'

/** Valor de sesión ficticio armado en el test (no es una credencial). */
const SESION_FICTICIA = ['sesion', 'comprador', 'ficticia'].join('-')

const leer = (idioma: string) =>
  JSON.parse(readFileSync(resolve(__dirname, `../../i18n/locales/${idioma}.json`), 'utf8')) as Record<string, Record<string, string>>

describe('Administrar desde Mi cuenta (google-cuenta-elevada)', () => {
  beforeEach(() => { logout.mockReset(); logout.mockResolvedValue({}) })

  it('el título depende de la cuenta: ADMIN o NEGOCIO', () => {
    expect(tituloAdministrar('ADMIN')).toBe('cuentaElevadaGoogle.tituloAdmin')
    expect(tituloAdministrar('NEGOCIO')).toBe('cuentaElevadaGoogle.tituloNegocio')
  })

  it('la tarjeta muestra título, frase y botón traducidos según la cuenta', () => {
    const admin = renderToStaticMarkup(createElement(AdministrarCuentaCard, { cuenta: 'ADMIN', onAdministrar: () => {} }))
    expect(admin).toContain('cuentaElevadaGoogle.tituloAdmin')
    expect(admin).toContain('cuentaElevadaGoogle.texto')
    expect(admin).toContain('cuentaElevadaGoogle.boton')
    const negocio = renderToStaticMarkup(createElement(AdministrarCuentaCard, { cuenta: 'NEGOCIO', onAdministrar: () => {} }))
    expect(negocio).toContain('cuentaElevadaGoogle.tituloNegocio')
    expect(negocio).not.toContain('cuentaElevadaGoogle.tituloAdmin')
  })

  it('revoca la sesión de comprador, la cierra local y va a /login con el correo precargado', async () => {
    const orden: string[] = []
    logout.mockImplementation(async () => { orden.push('servidor') })
    const navegar = vi.fn(() => { orden.push('navegar') })
    await irAAdministrar({
      token: SESION_FICTICIA,
      correo: 'admin.ficticio@hotclick.test',
      cerrarLocal: () => { orden.push('local') },
      avisar: () => { orden.push('aviso') },
      navegar,
    })
    expect(logout).toHaveBeenCalledWith(null, SESION_FICTICIA)
    expect(navegar).toHaveBeenCalledWith('/login', { correo: 'admin.ficticio@hotclick.test' })
    expect(orden).toEqual(['servidor', 'local', 'aviso', 'navegar'])
  })

  it('si el servidor falla, igual cierra y lleva a /login', async () => {
    logout.mockRejectedValue(new Error('red'))
    const navegar = vi.fn()
    const cerrarLocal = vi.fn()
    await irAAdministrar({ token: SESION_FICTICIA, correo: null, cerrarLocal, avisar: () => {}, navegar })
    expect(cerrarLocal).toHaveBeenCalled()
    expect(navegar).toHaveBeenCalledWith('/login', { correo: '' })
  })

  it.each(['es', 'en', 'pt'])('las claves existen y no están vacías en %s', (idioma) => {
    const bloque = leer(idioma).cuentaElevadaGoogle
    for (const clave of ['tituloAdmin', 'tituloNegocio', 'texto', 'boton', 'aviso']) {
      expect(bloque[clave]?.trim()).toBeTruthy()
    }
  })
})
