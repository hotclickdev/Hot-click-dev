import { afterEach, describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import i18n from '@/i18n'
import type { TFunction } from 'i18next'
import type { FormEvent, ReactNode } from 'react'
import { useRegisterFlow, type RegistroCompradorForm } from './useRegisterFlow'
import RegisterVerifyStep from './RegisterVerifyStep'

/* Acá se ejecuta el flujo de verdad: el hook corre dentro de un componente sonda
 * (patrón del repo: renderToStaticMarkup, sin DOM) y los servicios son espías,
 * así las pruebas ejercitan los handlers en vez de leer el código fuente. */
const espia = vi.hoisted(() => ({
  envio: vi.fn(),
  verificar: vi.fn(),
  consentimiento: vi.fn(),
  carrito: vi.fn(),
  toast: vi.fn(),
  navegar: vi.fn(),
}))

vi.mock('@/services/authService', () => ({
  authService: {
    sendVerification: (...a: unknown[]) => espia.envio(...a),
    verifyRegistration: (...a: unknown[]) => espia.verificar(...a),
    registrarConsentimiento: (...a: unknown[]) => espia.consentimiento(...a),
  },
}))
vi.mock('@/services/abandonedCartService', () => ({
  abandonedCartService: { getAbandonedCartBySession: (...a: unknown[]) => espia.carrito(...a) },
}))
vi.mock('@/components/ui/Toast', () => ({ useToast: () => espia.toast }))
vi.mock('react-router-dom', () => ({
  useNavigate: () => espia.navegar,
  useSearchParams: () => [new URLSearchParams()],
  Navigate: () => null,
}))
vi.mock('@/store/authStore', () => ({
  default: (seleccionar: (s: { login: unknown }) => unknown) => seleccionar({ login: () => {} }),
}))
vi.mock('@/store/cartStore', () => ({
  default: (seleccionar: (s: { addItem: unknown }) => unknown) => seleccionar({ addItem: () => true }),
}))
vi.mock('./RegistroMarco', () => ({
  default: ({ titulo, children }: { titulo?: string; children?: ReactNode }) =>
    createElement('section', { 'data-marco': titulo }, children),
}))
vi.mock('@/components/security/TurnstileCampo', () => ({
  default: ({ siteKey }: { siteKey?: string }) => (siteKey ? createElement('div', { 'data-turnstile': siteKey }) : null),
}))

const flush = async () => { await Promise.resolve(); await Promise.resolve() }

let usarFlujo: () => ReturnType<typeof useRegisterFlow> = useRegisterFlow
let flujo: ReturnType<typeof useRegisterFlow> | undefined

function Sonda() {
  flujo = usarFlujo()
  return null
}

function renderFlujo() {
  flujo = undefined
  renderToStaticMarkup(createElement(Sonda))
  return flujo!
}

const eventoFalso = { preventDefault: () => {} } as FormEvent

const propsVerify = (extras: Record<string, unknown> = {}) => ({
  t: i18n.t as TFunction,
  codigo: '', setCodigo: () => {},
  correoRegistro: 'prueba@ejemplo.cr',
  error: '', loading: false,
  onVerify: () => {}, onReenviar: () => {}, onBack: () => {},
  showCartRecovery: false, recoveryCart: null,
  addItem: () => true, onCloseCart: () => {}, onDoneCart: () => {},
  ...extras,
})

/** El texto del botón de reenvío va dentro de un `<button type="button">`:
 *  se mira el tramo de HTML desde ese botón hasta el texto. */
function botonReenvio(html: string, texto: string) {
  const fin = html.indexOf(texto)
  const inicio = html.lastIndexOf('<button', fin)
  return html.slice(inicio, fin)
}

describe('useRegisterFlow (ejecutado con sonda + servicios espía)', () => {
  afterEach(() => {
    vi.unstubAllEnvs()
    espia.envio.mockReset()
    espia.toast.mockReset()
    espia.consentimiento.mockReset()
    usarFlujo = useRegisterFlow
  })

  it('el primer envío sin contraseña no sale: la validación corre antes de pedir el código', async () => {
    const f = renderFlujo()
    await f.handleSubmit(eventoFalso)
    expect(espia.envio).not.toHaveBeenCalled()
    expect(espia.consentimiento).not.toHaveBeenCalled()
  })

  it('dos toques rápidos disparan un solo reenvío (guarda síncrona, no solo el estado del render)', async () => {
    espia.envio.mockImplementation(() => new Promise(() => {}))
    const f = renderFlujo()
    f.handleReenviar()
    f.handleReenviar()
    await flush()
    expect(espia.envio).toHaveBeenCalledTimes(1)
  })

  it('el reenvío manda declaraMayoriaEdad y avisa con el mensaje de éxito', async () => {
    espia.envio.mockResolvedValue({})
    const f = renderFlujo()
    await f.handleReenviar()
    expect(espia.envio).toHaveBeenCalledTimes(1)
    expect(espia.envio.mock.calls[0][0]).toMatchObject({ declaraMayoriaEdad: true })
    expect(espia.toast).toHaveBeenCalledWith({ message: i18n.t('register.resentSuccess'), type: 'success' })
  })

  it('un reenvío fallido no avisa como éxito', async () => {
    espia.envio.mockRejectedValue({ response: { data: { message: 'no' } } })
    const f = renderFlujo()
    await f.handleReenviar()
    expect(espia.toast).not.toHaveBeenCalled()
  })

  it('si Turnstile está configurado y no hay comprobante, el reenvío no sale', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_TURNSTILE_SITE_KEY', 'sitio-de-prueba')
    const mod = await import('./useRegisterFlow')
    usarFlujo = mod.useRegisterFlow
    const f = renderFlujo()
    await f.handleReenviar()
    expect(espia.envio).not.toHaveBeenCalled()
  })
})

describe('pantalla del código (render real del paso de verificación)', () => {
  it('con espera activa el reenvío queda apagado y muestra la cuenta', () => {
    const html = renderToStaticMarkup(createElement(
      RegisterVerifyStep,
      propsVerify({ cooldownReenvio: 5 }),
    ))
    expect(html).toContain(i18n.t('login.reenviarEn', { s: 5 }))
    expect(botonReenvio(html, i18n.t('login.reenviarEn', { s: 5 }))).toContain('disabled="')
  })

  it('sin espera ni comprobante pendiente, el reenvío queda disponible', () => {
    const html = renderToStaticMarkup(createElement(
      RegisterVerifyStep,
      propsVerify(),
    ))
    expect(botonReenvio(html, i18n.t('register.resend'))).not.toContain('disabled="')
  })

  it('con comprobante de Turnstile pedido y sin token, el reenvío queda apagado y el widget está en pantalla', () => {
    const apagado = renderToStaticMarkup(createElement(
      RegisterVerifyStep,
      propsVerify({ turnstileSiteKey: 'sitio-de-prueba', turnstileToken: '', setTurnstileToken: () => {}, turnstileRef: { current: null } }),
    ))
    expect(botonReenvio(apagado, i18n.t('register.resend'))).toContain('disabled="')
    expect(apagado).toContain('data-turnstile="sitio-de-prueba"')
  })

  it('con token listo, el reenvío queda disponible', () => {
    const prendido = renderToStaticMarkup(createElement(
      RegisterVerifyStep,
      propsVerify({ turnstileSiteKey: 'sitio-de-prueba', turnstileToken: 'tok', setTurnstileToken: () => {}, turnstileRef: { current: null } }),
    ))
    expect(botonReenvio(prendido, i18n.t('register.resend'))).not.toContain('disabled="')
  })
})

/* La página es quien decide limpiar el comprobante al volver: se prueba con el
 * hook sustituido para capturar el onBack real que recibe el paso de verificación. */
describe('página de registro: volver al formulario limpia el comprobante', () => {
  it('onBack pide el formulario y borra el token de Turnstile', async () => {
    const estadoPagina = vi.hoisted(() => ({
      step: 'verify',
      setStep: vi.fn(),
      setError: vi.fn(),
      setTurnstileToken: vi.fn(),
    }))
    let propsVerifyCapturadas: { onBack: () => void } | undefined
    vi.resetModules()
    vi.doMock('./useRegisterFlow', () => ({
      useRegisterFlow: () => ({
        t: i18n.t, navigate: espia.navegar,
        modo: 'comprador', setModo: () => {}, step: estadoPagina.step, setStep: estadoPagina.setStep,
        loading: false, error: '', setError: estadoPagina.setError,
        showCartRecovery: false, setShowCartRecovery: () => {}, recoveryCart: null, addItem: () => true,
        correoRegistro: 'prueba@ejemplo.cr', codigo: '', setCodigo: () => {},
        form: {} as RegistroCompradorForm, setForm: () => {},
        turnstileToken: 'tok-viejo', setTurnstileToken: estadoPagina.setTurnstileToken,
        turnstileRef: { current: null }, turnstileSiteKey: 'sitio-de-prueba',
        cooldownReenvio: 0, actualizarCampo: () => () => {},
        handleSubmit: () => {}, handleVerify: () => {}, handleReenviar: () => {},
      }),
    }))
    vi.doMock('./RegisterVerifyStep', () => ({
      default: (props: { onBack: () => void }) => { propsVerifyCapturadas = props; return null },
    }))
    const { default: RegisterPage } = await import('../RegisterPage')
    renderToStaticMarkup(createElement(RegisterPage))
    propsVerifyCapturadas!.onBack()
    expect(estadoPagina.setStep).toHaveBeenCalledWith('form')
    expect(estadoPagina.setTurnstileToken).toHaveBeenCalledWith('')
  })
})

/* ── Revisiones estáticas: reglas que el entorno node (sin DOM) no puede montar ── */
const leer = (ruta: string) => readFileSync(resolve(__dirname, ruta), 'utf8')

describe('Registro: reenvío del código con comprobación nueva (estático)', () => {
  const flujo = leer('./useRegisterFlow.ts')
  const verify = leer('./RegisterVerifyStep.tsx')
  const submit = flujo.slice(flujo.indexOf('const handleSubmit'), flujo.indexOf('const handleVerify'))
  const reenvio = flujo.slice(flujo.indexOf('const handleReenviar'))

  it('el reenvío usa una sola función de datos limpios, la misma del primer envío', () => {
    expect(flujo).toContain('const datosLimpios')
    expect(submit).toContain('datosLimpios()')
    expect(reenvio).toContain('datosLimpios()')
    expect(reenvio).not.toMatch(/\.\.\.form\b/)
  })

  it('correoRegistro guarda el correo ya limpio que se envió (con ese se verifica)', () => {
    expect(flujo).toMatch(/setCorreoRegistro\(datos\.correo\)/)
  })

  it('cada envío borra el comprobante usado y pide uno nuevo', () => {
    expect(submit).toContain("setTurnstileToken('')")
    expect(reenvio).toContain('turnstileRef.current?.reset()')
    expect(reenvio).toContain("setTurnstileToken('')")
  })

  it('la pantalla del código pide su propio comprobante con TurnstileCampo', () => {
    expect(verify).toContain('TurnstileCampo')
    expect(verify).toContain('turnstileSiteKey')
  })

  it('la guarda del reenvío es síncrona y pide comprobante nuevo', () => {
    expect(reenvio).toMatch(/if \(reenviandoRef\.current \|\| loading \|\| cooldownReenvio > 0\) return/)
    expect(reenvio).toMatch(/TURNSTILE_SITE_KEY && !turnstileToken/)
    expect(verify).toMatch(/turnstileSiteKey && !turnstileToken/)
  })

  it('hay espera entre reenvíos con COOLDOWN_REENVIO_SEG y el temporizador se limpia al desmontar', () => {
    expect(flujo).toContain("import { COOLDOWN_REENVIO_SEG } from './reenvioVerificacion'")
    expect(reenvio).toContain('setCooldownReenvio(COOLDOWN_REENVIO_SEG)')
    expect(flujo).toContain('clearInterval(id)')
    expect(verify).toContain('login.reenviarEn')
  })

  it('el botón de reenvío mide al menos 44 px y tiene foco visible', () => {
    expect(verify).toContain('min-h-[44px]')
    expect(verify).toContain('focus-visible:outline')
  })

  it('no deja rastro del código, el correo ni el comprobante en la consola', () => {
    expect(flujo).not.toMatch(/console\./)
    expect(verify).not.toMatch(/console\./)
  })
})
