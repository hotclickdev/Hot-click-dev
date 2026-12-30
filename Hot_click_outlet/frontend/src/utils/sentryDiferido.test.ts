import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const cliente = vi.hoisted(() => ({ initSentry: vi.fn(), syncSentryUser: vi.fn(), capturarExcepcion: vi.fn() }))
vi.mock('@/utils/sentryClient', () => cliente)

type Oyente = (e: unknown) => void
const oyentes = new Map<string, Oyente>()
const emitir = (tipo: string, extra: object) => oyentes.get(tipo)?.({ type: tipo, ...extra })

async function nuevo() {
  vi.resetModules()
  return import('./sentryDiferido')
}

describe('sentryDiferido', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    oyentes.clear()
    vi.stubGlobal('addEventListener', (tipo: string, fn: Oyente) => { oyentes.set(tipo, fn) })
    vi.stubGlobal('removeEventListener', (tipo: string) => { oyentes.delete(tipo) })
    vi.stubEnv('VITE_SENTRY_DSN', 'https://clave@example.invalid/1')
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('sin DSN no programa ni baja nada', async () => {
    vi.stubEnv('VITE_SENTRY_DSN', '')
    const s = await nuevo()
    const programar = vi.fn()
    expect(s.initSentry(programar)).toBe(false)
    s.syncSentryUser({ userId: 1 })
    s.capturarExcepcion(new Error('PRUEBA QA'))
    await vi.dynamicImportSettled()
    expect(programar).not.toHaveBeenCalled()
    expect(cliente.initSentry).not.toHaveBeenCalled()
  })

  it('inicia cuando toca y aplica el último usuario guardado', async () => {
    const s = await nuevo()
    let arrancar = () => {}
    expect(s.initSentry((fn) => { arrancar = fn })).toBe(true)
    s.syncSentryUser({ userId: 1 })
    s.syncSentryUser({ userId: 2, rol: 'CLIENTE' })
    expect(cliente.initSentry).not.toHaveBeenCalled()
    arrancar()
    await vi.waitFor(() => expect(cliente.initSentry).toHaveBeenCalledTimes(1))
    expect(cliente.syncSentryUser).toHaveBeenCalledTimes(1)
    expect(cliente.syncSentryUser).toHaveBeenCalledWith({ userId: 2, rol: 'CLIENTE' })
  })

  it('un error antes de la carga la adelanta, se envía una vez y después escucha el SDK', async () => {
    const s = await nuevo()
    s.initSentry(() => {})
    const error = new Error('PRUEBA QA temprano')
    emitir('error', { error })
    emitir('unhandledrejection', { reason: 'PRUEBA QA rechazo' })
    await vi.waitFor(() => expect(cliente.capturarExcepcion).toHaveBeenCalledTimes(2))
    expect(cliente.capturarExcepcion).toHaveBeenCalledWith(error, { mechanism: { handled: false, type: 'onerror' } })
    expect(cliente.initSentry.mock.invocationCallOrder[0]).toBeLessThan(cliente.capturarExcepcion.mock.invocationCallOrder[0])
    expect(oyentes.size).toBe(0)
  })

  it('los errores de pantalla (ErrorBoundary) llegan con su contexto', async () => {
    const s = await nuevo()
    s.initSentry(() => {})
    const contexto = { tags: { referencia: 'PRUEBA-QA' } }
    s.capturarExcepcion(new Error('PRUEBA QA'), contexto)
    await vi.waitFor(() => expect(cliente.capturarExcepcion).toHaveBeenCalledWith(expect.any(Error), contexto))
  })
})
