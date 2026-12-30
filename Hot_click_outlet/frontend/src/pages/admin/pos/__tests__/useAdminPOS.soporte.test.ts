import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'

const mocks = vi.hoisted(() => ({
  auth: {
    userName: 'Caja',
    userRole: 'EMPRENDEDOR',
    impersonando: false,
    impersonacionModo: null as string | null,
  },
  efectos: [] as Array<() => unknown>,
  setters: [] as Array<{ calls: unknown[] }>,
}))

vi.mock('react', async (importOriginal) => {
  const actual = await importOriginal<typeof import('react')>()
  return {
    ...actual,
    useEffect: (fn: () => void | (() => void), deps?: readonly unknown[]) => {
      mocks.efectos.push(fn as () => void)
      return actual.useEffect(fn, deps)
    },
    useState: <T,>(init: T | (() => T)) => {
      const [valor, set] = actual.useState<T>(init)
      const registro = { calls: [] as unknown[] }
      mocks.setters.push(registro)
      return [valor, (siguiente: T) => { registro.calls.push(siguiente); set(siguiente) }] as const
    },
  }
})

const getCajaActiva = vi.fn()
const abrirCaja = vi.fn()
const showToast = vi.fn()

vi.mock('@/services/posService', () => ({
  posService: {
    getCajaActiva: () => getCajaActiva(),
    abrirCaja: (dto: unknown) => abrirCaja(dto),
    crearQrSesion: vi.fn(),
    cotizarVenta: vi.fn(async () => null),
  },
}))
vi.mock('@/services/crmService', () => ({ crmService: {} }))
vi.mock('@/components/ui/Toast', () => ({ useToast: () => ({ showToast }) }))
vi.mock('react-router-dom', () => ({ useNavigate: () => vi.fn() }))
vi.mock('@/app/useRutaPanel', () => ({ default: () => '/pyme' }))
vi.mock('@/store/authStore', () => ({ default: (sel: (s: typeof mocks.auth) => unknown) => sel(mocks.auth) }))
vi.mock('@/store/posStore', () => ({ default: () => ({ bodegaId: 1 }) }))
vi.mock('@/components/pos/POSProductSearch', () => ({ default: () => null }))
vi.mock('./ClienteSelector', () => ({ default: () => null }))

const { useAdminPOS } = await import('../useAdminPOS')

const sobre = (data: unknown) => ({ success: true, data })
const esperar = () => new Promise((r) => setTimeout(r, 0))

async function montarCaja() {
  let pos!: ReturnType<typeof useAdminPOS>
  function Sonda() {
    pos = useAdminPOS()
    return null
  }
  renderToStaticMarkup(createElement(Sonda))
  const efectos = mocks.efectos.splice(0)
  for (const efecto of efectos) efecto()
  await esperar()
  return pos
}

const setStep = () => mocks.setters[0]?.calls ?? []
const objetosReporte = () =>
  mocks.setters.flatMap((s) => s.calls).filter((c) => c && typeof c === 'object' && 'mensaje' in (c as object))

describe('POS en soporte modo lectura sin turno activo', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.efectos.length = 0
    mocks.setters.length = 0
    mocks.auth = { ...mocks.auth, impersonando: false, impersonacionModo: null }
    getCajaActiva.mockResolvedValue(sobre(null))
    abrirCaja.mockResolvedValue(sobre({ id: 7, montoInicial: 0 }))
  })

  it.each(['LECTURA', null])('al montar con modo %s no abre caja y pasa a apertura sin error', async (modo) => {
    mocks.auth.impersonando = true
    mocks.auth.impersonacionModo = modo
    const pos = await montarCaja()
    expect(getCajaActiva).toHaveBeenCalledTimes(1)
    expect(abrirCaja).not.toHaveBeenCalled()
    expect(showToast).not.toHaveBeenCalled()
    expect(objetosReporte()).toHaveLength(0)
    expect(pos.reportePendiente).toBeNull()
    expect(setStep()).toContain('apertura')
  })

  it('al pulsar abrir avisa modo solo lectura y no llama al servidor', async () => {
    mocks.auth.impersonando = true
    mocks.auth.impersonacionModo = 'LECTURA'
    const pos = await montarCaja()
    const abierto = await pos.handleAbrir()
    expect(abierto).toBe(false)
    expect(abrirCaja).not.toHaveBeenCalled()
    expect(showToast).toHaveBeenCalledWith('Modo solo lectura: habilitá el modo escritura para abrir la caja.', 'info')
    expect(showToast).not.toHaveBeenCalledWith(expect.anything(), 'error')
    expect(objetosReporte()).toHaveLength(0)
    expect(pos.reportePendiente).toBeNull()
  })

  it('con modo ESCRITURA conserva la apertura automática', async () => {
    mocks.auth.impersonando = true
    mocks.auth.impersonacionModo = 'ESCRITURA'
    await montarCaja()
    expect(abrirCaja).toHaveBeenCalledTimes(1)
    expect(showToast).not.toHaveBeenCalled()
    expect(setStep()).toContain('venta')
  })

  it('dueño normal conserva la apertura automática', async () => {
    const pos = await montarCaja()
    expect(abrirCaja).toHaveBeenCalledTimes(1)
    expect(showToast).not.toHaveBeenCalled()
    expect(setStep()).toContain('venta')
    expect((await pos.handleAbrir())).toBe(true)
    expect(abrirCaja).toHaveBeenCalledTimes(2)
  })

  it('en modo lectura con turno activo entra directo a venta', async () => {
    mocks.auth.impersonando = true
    mocks.auth.impersonacionModo = 'LECTURA'
    getCajaActiva.mockResolvedValue(sobre({ id: 3 }))
    await montarCaja()
    expect(abrirCaja).not.toHaveBeenCalled()
    expect(setStep()).toContain('venta')
  })
})
