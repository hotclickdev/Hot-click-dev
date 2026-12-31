import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import axios, { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios'

vi.mock('@/utils/sentryDiferido', () => ({ syncSentryUser: vi.fn() }))
vi.mock('@/utils/analytics', () => ({ identifyUser: vi.fn(), resetAnalyticsUser: vi.fn() }))

import api from '@/services/api'
import useAuthStore from '@/store/authStore'
import { esTokenSoporte } from '@/utils/sesionSoporte'

const token = (claims: object) => `h.${btoa(JSON.stringify(claims))}.s`
const ADMIN = token({ rol: 'ADMIN' })
const SOPORTE = token({ rol: 'EMPRENDEDOR', impersonando: true, empresaId: 7 })

const siempre401: AxiosAdapter = (config: InternalAxiosRequestConfig) =>
  Promise.reject(new AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config, null, {
    status: 401, statusText: 'Unauthorized', data: {}, headers: {}, config,
  }))

describe('api: un 401 con sesión de soporte no se renueva con la cookie del administrador', () => {
  const location = { href: '', pathname: '/pyme/bodegas', search: '' }
  let guardado: string

  beforeEach(() => {
    location.href = ''
    vi.stubGlobal('location', location)
    vi.stubGlobal('localStorage', { getItem: () => guardado, setItem: () => {}, removeItem: () => {} })
    useAuthStore.getState().login({ accessToken: ADMIN, rol: 'ADMIN' })
    useAuthStore.getState().impersonar({ accessToken: SOPORTE, rol: 'EMPRENDEDOR', empresaId: 7, modo: 'ESCRITURA' })
    guardado = JSON.stringify({ state: { token: SOPORTE } })
    api.defaults.adapter = siempre401
  })
  afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); delete api.defaults.adapter })

  it('no repite la escritura, sale del soporte y vuelve a la consola', async () => {
    const refresh = vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: ADMIN } })
    await expect(api.post('/bodegas', { nombre: 'X' })).rejects.toMatchObject({ response: { status: 401 } })
    expect(refresh).not.toHaveBeenCalled()
    expect(useAuthStore.getState().impersonando).toBe(false)
    expect(useAuthStore.getState().token).toBe(ADMIN)
    expect(location.href).toBe('/plataforma')
  })

  it('una petición en vuelo con el token de soporte viejo no se repite ni cierra la sesión actual', async () => {
    const refresh = vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: ADMIN } })
    useAuthStore.getState().salirImpersonacion()
    await expect(api.post('/bodegas', { nombre: 'X' })).rejects.toBeTruthy()
    expect(refresh).not.toHaveBeenCalled()
    expect(location.href).toBe('')
  })

  it('esTokenSoporte solo reconoce el claim impersonando', () => {
    expect(esTokenSoporte(`Bearer ${SOPORTE}`)).toBe(true)
    for (const v of [`Bearer ${ADMIN}`, 'Bearer basura', '', undefined]) expect(esTokenSoporte(v)).toBe(false)
  })
})
