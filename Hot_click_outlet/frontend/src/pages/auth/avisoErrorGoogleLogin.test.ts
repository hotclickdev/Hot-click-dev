import { afterEach, describe, expect, it, vi } from 'vitest'
import { createElement, createRef } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import i18n from '@/i18n'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import type { TurnstileInstance } from '@marsidev/react-turnstile'
import LoginFormStep from './LoginFormStep'
import { CLAVE_AVISO_SSO, guardarAvisoErrorSso, tomarAvisoErrorSso } from '../sso/avisoErrorSso'

function almacenEnMemoria(): Storage {
  const datos = new Map<string, string>()
  return {
    get length() { return datos.size },
    clear: () => datos.clear(),
    getItem: (k: string) => datos.get(k) ?? null,
    key: (i: number) => [...datos.keys()][i] ?? null,
    removeItem: (k: string) => { datos.delete(k) },
    setItem: (k: string, v: string) => { datos.set(k, v) },
  }
}

const nada = () => {}
const pintarLogin = () => renderToStaticMarkup(createElement(MemoryRouter, null, createElement(LoginFormStep, {
  correo: '', setCorreo: nada, contrasena: '', setContrasena: nada,
  error: '', needsVerification: false, needsPasswordReset: false,
  resendLoading: false, loading: false, turnstileToken: '',
  turnstileRef: createRef<TurnstileInstance>(), turnstileSiteKey: undefined, clerkEnabled: false,
  setTurnstileToken: nada, onSubmit: nada, onResendVerification: nada, onIngresarCodigo: nada, onForgot: nada,
})))

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('H-112: aviso de fallo de Google en /login', () => {
  it('muestra el motivo guardado en una alerta y lo borra al leerlo', () => {
    const almacen = almacenEnMemoria()
    vi.stubGlobal('sessionStorage', almacen)
    const texto = i18n.t('login.googleCuentaProtegida')
    guardarAvisoErrorSso(texto)
    expect(almacen.getItem(CLAVE_AVISO_SSO)).toBe(texto)

    const html = pintarLogin()
    expect(html).toMatch(new RegExp(`role="alert"[^>]*>${texto}<`))
    expect(almacen.getItem(CLAVE_AVISO_SSO)).toBeNull()

    expect(pintarLogin()).not.toContain(texto)
  })

  it('sin aviso guardado no pinta alerta', () => {
    vi.stubGlobal('sessionStorage', almacenEnMemoria())
    expect(pintarLogin()).not.toContain('role="alert"')
  })

  it('sin storage disponible no rompe', () => {
    expect(tomarAvisoErrorSso({ getItem: () => { throw new Error('x') }, removeItem: nada })).toBe('')
  })

  it('el texto existe en es, en y pt', () => {
    for (const idioma of [es, en, pt] as Array<{ login: { googleCuentaProtegida?: string } }>) {
      expect(idioma.login.googleCuentaProtegida).toBeTruthy()
    }
  })
})
