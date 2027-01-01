// @vitest-environment happy-dom
import { act, renderHook } from '@testing-library/react'
import { StrictMode } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  reenviarCodigoNegocio: vi.fn(),
  verificarCorreoNegocio: vi.fn(),
  toast: vi.fn(),
  setCorreoVerificado: vi.fn(),
}))

vi.mock('@/services/authService', () => ({
  authService: {
    reenviarCodigoNegocio: mocks.reenviarCodigoNegocio,
    verificarCorreoNegocio: mocks.verificarCorreoNegocio,
  },
}))

vi.mock('@/components/ui/Toast', () => ({ useToast: () => mocks.toast }))

vi.mock('@/store/authStore', () => ({
  default: (sel: (s: object) => unknown) => sel({ setCorreoVerificado: mocks.setCorreoVerificado }),
}))

import { useVerificarCorreoOtp } from './useVerificarCorreoOtp'

describe('useVerificarCorreoOtp', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.setSystemTime(0)
    mocks.reenviarCodigoNegocio.mockReset()
    mocks.verificarCorreoNegocio.mockReset()
    mocks.toast.mockReset()
    mocks.setCorreoVerificado.mockReset()
  })
  afterEach(() => vi.useRealTimers())

  it('si el reenvío falla no arranca la espera y se puede reintentar enseguida', async () => {
    mocks.reenviarCodigoNegocio.mockRejectedValue(new Error('sin conexión'))
    const { result } = renderHook(() => useVerificarCorreoOtp('a@b.com'))
    await act(async () => { await result.current.reenviar() })
    expect(result.current.segundosReenvio).toBe(0)
    await act(async () => { await result.current.reenviar() })
    expect(mocks.reenviarCodigoNegocio).toHaveBeenCalledTimes(2)
  })

  it('un reenvío exitoso arranca la espera; un segundo envío en marcha no duplica la llamada', async () => {
    let resolver!: () => void
    mocks.reenviarCodigoNegocio.mockImplementation(() => new Promise<void>((res) => { resolver = res }))
    const { result } = renderHook(() => useVerificarCorreoOtp('a@b.com'))
    await act(async () => { void result.current.reenviar() })
    expect(result.current.segundosReenvio).toBe(0)
    await act(async () => { await result.current.reenviar() })
    expect(mocks.reenviarCodigoNegocio).toHaveBeenCalledTimes(1)
    await act(async () => { resolver() })
    expect(result.current.segundosReenvio).toBe(60)
    act(() => { vi.advanceTimersByTime(1000) })
    expect(result.current.segundosReenvio).toBe(59)
  })

  it('en StrictMode la cuenta regresiva arranca igual', async () => {
    mocks.reenviarCodigoNegocio.mockResolvedValue(undefined)
    const { result } = renderHook(() => useVerificarCorreoOtp('a@b.com'), { wrapper: StrictMode })
    await act(async () => { await result.current.reenviar() })
    expect(result.current.segundosReenvio).toBe(60)
  })

  it('una verificación que responde después de cambiar el correo se descarta', async () => {
    let resolver!: () => void
    mocks.verificarCorreoNegocio.mockImplementation(() => new Promise<void>((res) => { resolver = res }))
    const { result, rerender } = renderHook((correo: string) => useVerificarCorreoOtp(correo), { initialProps: 'a@b.com' })
    await act(async () => { result.current.setCodigoVerif('123456') })
    await act(async () => { void result.current.verificar({ preventDefault: vi.fn() } as unknown as Parameters<typeof result.current.verificar>[0]) })
    rerender('c@d.com')
    await act(async () => { resolver() })
    expect(result.current.verificado).toBe(false)
    expect(mocks.setCorreoVerificado).not.toHaveBeenCalled()
  })

  it('un desmonte con el reenvío en marcha no deja un temporizador huérfano', async () => {
    let resolver!: () => void
    mocks.reenviarCodigoNegocio.mockImplementation(() => new Promise<void>((res) => { resolver = res }))
    const { result, unmount } = renderHook(() => useVerificarCorreoOtp('a@b.com'))
    await act(async () => { void result.current.reenviar() })
    unmount()
    await act(async () => { resolver(); await Promise.resolve() })
    expect(vi.getTimerCount()).toBe(0)
  })

  it('al cambiar el correo se reinician lo verificado y la espera', async () => {
    mocks.reenviarCodigoNegocio.mockResolvedValue(undefined)
    mocks.verificarCorreoNegocio.mockResolvedValue(undefined)
    const { result, rerender } = renderHook((correo: string) => useVerificarCorreoOtp(correo), { initialProps: 'a@b.com' })
    await act(async () => { await result.current.reenviar() })
    expect(result.current.segundosReenvio).toBe(60)
    await act(async () => { result.current.setCodigoVerif('123456') })
    await act(async () => { await result.current.verificar({ preventDefault: vi.fn() } as unknown as Parameters<typeof result.current.verificar>[0]) })
    expect(result.current.verificado).toBe(true)
    rerender('c@d.com')
    expect(result.current.verificado).toBe(false)
    expect(result.current.segundosReenvio).toBe(0)
  })
})
