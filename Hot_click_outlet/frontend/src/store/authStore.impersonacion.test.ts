import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/utils/sentryDiferido', () => ({
  syncSentryUser: vi.fn(),
}))
vi.mock('@/utils/analytics', () => ({
  identifyUser: vi.fn(),
  resetAnalyticsUser: vi.fn(),
}))

import useAuthStore from '@/store/authStore'
import type { AuthResponse } from '@/types/auth'

function authData(overrides: Partial<AuthResponse> = {}): AuthResponse {
  return {
    accessToken: 'header.' + btoa(JSON.stringify({ rol: 'ADMIN', userId: 1 })) + '.sig',
    id: 1,
    correo: 'andres@hotclick.cr',
    rol: 'ADMIN',
    nombre: 'Andrés',
    empresaId: null,
    empresaSlug: null,
    empresaNombre: null,
    permisos: [],
    ...overrides,
  }
}

describe('authStore impersonación', () => {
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
      impersonando: false,
      adminOriginal: null,
    })
  })

  it('impersonar guarda sesión admin y no cambia identidad; sí el tenant', () => {
    useAuthStore.getState().login(authData())
    useAuthStore.getState().impersonar({
      accessToken: 'imp.token',
      id: 1,
      correo: 'andres@hotclick.cr',
      rol: 'EMPRENDEDOR',
      nombre: 'Andrés',
      empresaId: 55,
      empresaSlug: 'hotclick2',
      empresaNombre: 'HotClick2',
      permisos: [],
    })

    const s = useAuthStore.getState()
    expect(s.impersonando).toBe(true)
    expect(s.userId).toBe(1)
    expect(s.userEmail).toBe('andres@hotclick.cr')
    expect(s.userName).toBe('Andrés')
    expect(s.userRole).toBe('EMPRENDEDOR')
    expect(s.empresaId).toBe(55)
    expect(s.empresaSlug).toBe('hotclick2')
    expect(s.empresaNombre).toBe('HotClick2')
    expect(s.adminOriginal?.userRole).toBe('ADMIN')
    expect(s.adminOriginal?.token).toBeTruthy()
  })

  it('salirImpersonacion restaura la sesión ADMIN', () => {
    useAuthStore.getState().login(authData())
    useAuthStore.getState().impersonar({
      accessToken: 'imp.token',
      rol: 'EMPRENDEDOR',
      empresaId: 55,
      empresaSlug: 'hotclick2',
      empresaNombre: 'HotClick2',
    })
    useAuthStore.getState().salirImpersonacion()

    const s = useAuthStore.getState()
    expect(s.impersonando).toBe(false)
    expect(s.adminOriginal).toBeNull()
    expect(s.userRole).toBe('ADMIN')
    expect(s.empresaId).toBeNull()
  })

  it('login y logout limpian flags de impersonación', () => {
    useAuthStore.getState().login(authData())
    useAuthStore.getState().impersonar({
      accessToken: 'imp.token',
      rol: 'EMPRENDEDOR',
      empresaId: 55,
    })
    useAuthStore.getState().login(authData({ accessToken: 'new.admin.token' }))
    expect(useAuthStore.getState().impersonando).toBe(false)
    expect(useAuthStore.getState().adminOriginal).toBeNull()

    useAuthStore.getState().impersonar({
      accessToken: 'imp2',
      rol: 'EMPRENDEDOR',
      empresaId: 9,
    })
    useAuthStore.getState().logout()
    expect(useAuthStore.getState().impersonando).toBe(false)
    expect(useAuthStore.getState().adminOriginal).toBeNull()
    expect(useAuthStore.getState().token).toBeNull()
  })

  it('no persiste refreshToken en el estado (solo cookie HttpOnly)', () => {
    useAuthStore.getState().login(authData({ refreshToken: 'should-not-store' }))
    expect(useAuthStore.getState()).not.toHaveProperty('refreshToken')
  })
  it('impersonar arranca en solo lectura; habilitar escritura cambia token y modo; salir limpia', () => {
    useAuthStore.getState().login(authData())
    useAuthStore.getState().impersonar({ accessToken: 'imp.lectura', rol: 'EMPRENDEDOR', empresaId: 7 })
    expect(useAuthStore.getState().impersonacionModo).toBe('LECTURA')

    useAuthStore.getState().habilitarEscrituraImpersonacion('imp.escritura', 1_700_000_000_000)
    expect(useAuthStore.getState().token).toBe('imp.escritura')
    expect(useAuthStore.getState().impersonacionModo).toBe('ESCRITURA')
    expect(useAuthStore.getState().impersonacionEscrituraHasta).toBe(1_700_000_000_000)

    useAuthStore.getState().salirImpersonacion()
    expect(useAuthStore.getState().impersonacionModo).toBeNull()
    expect(useAuthStore.getState().impersonacionEscrituraHasta).toBeNull()
  })

  it('entrar con motivo deja la sesión en escritura con su vencimiento', () => {
    useAuthStore.getState().login(authData())
    useAuthStore.getState().impersonar({
      accessToken: 'imp.escritura', rol: 'EMPRENDEDOR', empresaId: 7, modo: 'ESCRITURA', expiraEn: 1_700_000_000_000,
    })
    expect(useAuthStore.getState().impersonacionModo).toBe('ESCRITURA')
    expect(useAuthStore.getState().impersonacionEscrituraHasta).toBe(1_700_000_000_000)
  })

  it('habilitar escritura sin sesión de soporte no cambia nada', () => {
    useAuthStore.getState().login(authData({ accessToken: 'admin.token' }))
    useAuthStore.getState().habilitarEscrituraImpersonacion('otro', null)
    expect(useAuthStore.getState().token).toBe('admin.token')
    expect(useAuthStore.getState().impersonacionModo).toBeNull()
  })
})
