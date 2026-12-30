import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import axios, { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios'

vi.mock('@/utils/sentryDiferido', () => ({ syncSentryUser: vi.fn() }))
vi.mock('@/utils/analytics', () => ({ identifyUser: vi.fn(), resetAnalyticsUser: vi.fn() }))

import api from '@/services/api'
import useAuthStore from '@/store/authStore'

const token = (claims: object) => `h.${btoa(JSON.stringify(claims))}.s`
const ADMIN = token({ rol: 'ADMIN', userId: 1 })
const ADMIN_RENOVADO = token({ rol: 'ADMIN', userId: 1, permisos: ['X'] })
const SOPORTE = token({ rol: 'EMPRENDEDOR', impersonando: true, empresaId: 7 })

const siempre401: AxiosAdapter = (config: InternalAxiosRequestConfig) =>
  Promise.reject(new AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config, null, {
    status: 401, statusText: 'Unauthorized', data: {}, headers: {}, config,
  }))

describe('api: refresh no mezcla la cookie del ADMIN en una sesión de soporte', () => {
  const location = { href: '', pathname: '/pyme/bodegas', search: '' }
  let guardado: string
  let removeItem: ReturnType<typeof vi.fn>

  beforeEach(() => {
    location.href = ''
    vi.stubGlobal('location', location)
    removeItem = vi.fn()
    vi.stubGlobal('localStorage', { getItem: () => guardado, setItem: () => {}, removeItem })
    useAuthStore.getState().login({ accessToken: ADMIN, rol: 'ADMIN', id: 1 })
    useAuthStore.getState().impersonar({ accessToken: SOPORTE, rol: 'EMPRENDEDOR', empresaId: 7, modo: 'ESCRITURA' })
    guardado = JSON.stringify({ state: { token: SOPORTE } })
    api.defaults.adapter = siempre401
  })
  afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); delete api.defaults.adapter })

  it('un 401 en modo soporte no llama a /api/auth/refresh, restaura el ADMIN y navega a /plataforma', async () => {
    const refresh = vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: ADMIN_RENOVADO } })
    await expect(api.post('/bodegas', { nombre: 'X' })).rejects.toMatchObject({ response: { status: 401 } })
    expect(refresh).not.toHaveBeenCalled()
    expect(removeItem).not.toHaveBeenCalled()
    const s = useAuthStore.getState()
    expect(s.impersonando).toBe(false)
    expect(s.adminOriginal).toBeNull()
    expect(s.token).toBe(ADMIN)
    expect(s.userRole).toBe('ADMIN')
    expect(location.href).toBe('/plataforma')
  })

  it('updateAccessToken con JWT de ADMIN en modo soporte restaura la sesión original aplicando el token y permisos renovados', () => {
    useAuthStore.getState().updateAccessToken(ADMIN_RENOVADO)
    const s = useAuthStore.getState()
    expect(s.impersonando).toBe(false)
    expect(s.adminOriginal).toBeNull()
    expect(s.token).toBe(ADMIN_RENOVADO)
    expect(s.permissions).toEqual(['X'])
    expect(s.userRole).toBe('ADMIN')
    expect(s.empresaId).toBeNull()
  })

  it('un 401 de un token de soporte anterior no cierra la sesión de soporte vigente', async () => {
    const SOPORTE_VIEJO = token({ rol: 'EMPRENDEDOR', impersonando: true, empresaId: 3 })
    guardado = JSON.stringify({ state: { token: SOPORTE_VIEJO } })
    await expect(api.get('/bodegas')).rejects.toMatchObject({ response: { status: 401 } })
    const s = useAuthStore.getState()
    expect(s.impersonando).toBe(true)
    expect(s.token).toBe(SOPORTE)
    expect(location.href).toBe('')
  })

  it('una renovación del ADMIN que termina después de entrar a «Ver como» no saca del soporte', async () => {
    useAuthStore.getState().salirImpersonacion()
    guardado = JSON.stringify({ state: { token: ADMIN } })
    vi.spyOn(axios, 'post').mockImplementation(async () => {
      useAuthStore.getState().impersonar({ accessToken: SOPORTE, rol: 'EMPRENDEDOR', empresaId: 7 })
      return { data: { accessToken: ADMIN_RENOVADO } }
    })
    const adaptador = vi.fn(siempre401)
    api.defaults.adapter = adaptador

    await expect(api.get('/admin/dashboard')).rejects.toMatchObject({ response: { status: 401 } })

    expect(adaptador).toHaveBeenCalledTimes(1)
    expect(useAuthStore.getState().impersonando).toBe(true)
    expect(useAuthStore.getState().token).toBe(SOPORTE)
    useAuthStore.getState().salirImpersonacion()
    expect(useAuthStore.getState().token).toBe(ADMIN_RENOVADO)
  })

  it('un 401 de 2FA mientras impersona no expulsa de la sesión de soporte', async () => {
    await expect(api.post('/auth/2fa/verificar', { codigo: '123456' })).rejects.toMatchObject({ response: { status: 401 } })
    const s = useAuthStore.getState()
    expect(s.impersonando).toBe(true)
    expect(s.adminOriginal).not.toBeNull()
    expect(s.token).toBe(SOPORTE)
    expect(location.href).toBe('')
  })

  it('un 401 con Authorization del ADMIN (petición en vuelo) mientras impersona no expulsa de la sesión de soporte', async () => {
    guardado = JSON.stringify({ state: { token: ADMIN, impersonando: true, adminOriginal: { token: ADMIN } } })
    const refresh = vi.spyOn(axios, 'post').mockResolvedValue({ data: {} })
    await expect(api.post('/bodegas', { nombre: 'X' })).rejects.toMatchObject({ response: { status: 401 } })
    expect(refresh).not.toHaveBeenCalled()
    const s = useAuthStore.getState()
    expect(s.impersonando).toBe(true)
    expect(s.token).toBe(SOPORTE)
    expect(location.href).toBe('')
  })
})
