import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/utils/sentryDiferido', () => ({ syncSentryUser: vi.fn() }))
vi.mock('@/utils/analytics', () => ({ identifyUser: vi.fn(), resetAnalyticsUser: vi.fn() }))

import useAuthStore from '@/store/authStore'
import type { AuthResponse } from '@/types/auth'

function comprador(overrides: Partial<AuthResponse> = {}): AuthResponse {
  return {
    accessToken: 'header.' + btoa(JSON.stringify({ rol: 'USUARIO_FINAL', sesionComprador: true })) + '.sig',
    id: 7,
    correo: 'admin.ficticio@hotclick.test',
    rol: 'USUARIO_FINAL',
    permisos: [],
    ...overrides,
  }
}

describe('authStore: sesión de comprador de una cuenta elevada (Google)', () => {
  beforeEach(() => {
    useAuthStore.getState().logout()
  })

  it('guarda cuentaElevada y queda como comprador, sin admin ni negocio', () => {
    useAuthStore.getState().login(comprador({ cuentaElevada: 'ADMIN' }))
    const s = useAuthStore.getState()
    expect(s.cuentaElevada).toBe('ADMIN')
    expect(s.userRole).toBe('USUARIO_FINAL')
    expect(s.isAdmin()).toBe(false)
    expect(s.empresaId).toBeNull()
    expect(s.permissions).toEqual([])
  })

  it('NEGOCIO también se guarda; un valor desconocido no', () => {
    useAuthStore.getState().login(comprador({ cuentaElevada: 'NEGOCIO' }))
    expect(useAuthStore.getState().cuentaElevada).toBe('NEGOCIO')
    useAuthStore.getState().login(comprador({ cuentaElevada: 'OTRO' as unknown as 'ADMIN' }))
    expect(useAuthStore.getState().cuentaElevada).toBeNull()
  })

  it('un login normal y el logout lo dejan en null', () => {
    useAuthStore.getState().login(comprador({ cuentaElevada: 'ADMIN' }))
    useAuthStore.getState().login(comprador())
    expect(useAuthStore.getState().cuentaElevada).toBeNull()
    useAuthStore.getState().login(comprador({ cuentaElevada: 'ADMIN' }))
    useAuthStore.getState().logout()
    expect(useAuthStore.getState().cuentaElevada).toBeNull()
  })
})
