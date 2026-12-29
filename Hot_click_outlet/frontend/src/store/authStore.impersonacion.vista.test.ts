import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/utils/sentryDiferido', () => ({
  syncSentryUser: vi.fn(),
}))
vi.mock('@/utils/analytics', () => ({
  identifyUser: vi.fn(),
  resetAnalyticsUser: vi.fn(),
}))

import useAuthStore from './authStore'
import { esDuenoNegocio } from '@/utils/rolEquipo'
import type { AuthResponse } from '@/types/auth'

function payload(overrides: Partial<AuthResponse> = {}): AuthResponse {
  return {
    accessToken: 'soporte',
    rol: 'EMPRENDEDOR',
    empresaId: 1,
    ...overrides,
  }
}

describe('Ver como el negocio: la vista es la del dueño', () => {
  beforeEach(() => {
    useAuthStore.setState({
      token: null,
      userId: null,
      userEmail: null,
      userRole: null,
      userName: null,
      empresaId: null,
      empresaSlug: null,
      empresaNombre: null,
      permissions: [],
      roles: [],
      rolEquipo: null,
      capacidades: null,
      correoVerificado: false,
      cuentaElevada: null,
      impersonando: false,
      impersonacionModo: null,
      impersonacionEscrituraHasta: null,
      adminOriginal: null,
    })
  })

  it('entra como propietario y al salir recupera la sesión del admin', () => {
    useAuthStore.setState({
      token: 'admin',
      userRole: 'ADMIN',
      userId: 9,
      userEmail: 'soporte@hotclick.cr',
      empresaId: null,
      rolEquipo: null,
      capacidades: null,
    })

    useAuthStore.getState().impersonar(payload())

    expect(useAuthStore.getState().impersonando).toBe(true)
    expect(useAuthStore.getState().impersonacionModo).toBe('LECTURA')
    expect(useAuthStore.getState().rolEquipo).toBe('PROPIETARIO')
    expect(esDuenoNegocio(useAuthStore.getState().rolEquipo)).toBe(true)
    expect(useAuthStore.getState().adminOriginal?.token).toBe('admin')

    useAuthStore.getState().salirImpersonacion()

    const s = useAuthStore.getState()
    expect(s.token).toBe('admin')
    expect(s.userRole).toBe('ADMIN')
    expect(s.empresaId).toBeNull()
    expect(s.rolEquipo).toBeNull()
    expect(s.capacidades).toBeNull()
    expect(s.impersonando).toBe(false)
    expect(s.impersonacionModo).toBeNull()
    expect(s.impersonacionEscrituraHasta).toBeNull()
    expect(s.adminOriginal).toBeNull()
  })

  it('respeta el rol de equipo si el servidor lo envía', () => {
    useAuthStore.setState({ token: 'admin', userRole: 'ADMIN' })

    useAuthStore.getState().impersonar(payload({ rolEquipo: 'EDITOR', modo: 'ESCRITURA' }))

    expect(useAuthStore.getState().rolEquipo).toBe('EDITOR')
    expect(useAuthStore.getState().impersonacionModo).toBe('ESCRITURA')
  })
})
