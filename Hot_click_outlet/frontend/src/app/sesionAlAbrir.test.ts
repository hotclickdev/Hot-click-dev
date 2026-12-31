/**
 * Abrir o recargar el panel con el access token vencido (15 min): la guarda renueva con la cookie antes de decidir,
 * y la renovación es una sola aunque varias peticiones reciban 401 (un refresh reutilizado cierra todas las sesiones).
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import axios, { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios'
import { hooksMontaje } from '@/test-utils/hooksMontaje'

// El store enlaza su almacenamiento al crearse: tiene que existir antes de importarlo, y es el mismo en todas las pruebas.
const almacen = await vi.hoisted(async () => {
  const { instalarStorageEnMemoria } = await import('@/test-utils/storageEnMemoria')
  return instalarStorageEnMemoria().local
})

vi.mock('@/utils/sentryDiferido', () => ({ syncSentryUser: vi.fn() }))
vi.mock('@/utils/analytics', () => ({ identifyUser: vi.fn(), resetAnalyticsUser: vi.fn() }))
vi.mock('react', async (original) => {
  const { hooksMontaje: h } = await import('@/test-utils/hooksMontaje')
  return { ...(await original<typeof import('react')>()), useState: h.useState, useRef: h.useRef, useEffect: h.useEffect }
})
vi.mock('react-router-dom', async (original) => ({
  ...(await original<typeof import('react-router-dom')>()),
  useLocation: () => ({ pathname: '/emprendedor/pos', search: '' }),
}))
vi.mock('@/store/authStore', async (original) => {
  const real = await original<typeof import('@/store/authStore')>()
  const enVivo = (selector?: (s: unknown) => unknown) =>
    selector ? selector(real.default.getState()) : real.default.getState()
  return { ...real, default: Object.assign(enVivo, real.default) }
})

import { Navigate } from 'react-router-dom'
import { ProtectedRoute } from '@/app/routeGuards'
import api from '@/services/api'
import useAuthStore from '@/store/authStore'

const token = (exp: number, n = 0) => `h.${btoa(JSON.stringify({ exp, n }))}.s`
const AHORA = Math.floor(Date.now() / 1000)
const VENCIDO = token(AHORA - 60)
const NUEVO = token(AHORA + 900, 1)
const HIJOS = 'contenido-protegido'

const rechazo = (status: number) => new AxiosError('x', 'ERR', undefined, null, {
  status, statusText: '', data: {}, headers: {}, config: {} as InternalAxiosRequestConfig,
})

function pintar() {
  hooksMontaje.nuevoPintado()
  return ProtectedRoute({ children: HIJOS }) as unknown
}
const esLogin = (r: unknown) => (r as { type?: unknown } | null)?.type === Navigate
const rechazoDe = (config: InternalAxiosRequestConfig) =>
  new AxiosError('x', 'ERR', config, null, { status: 401, statusText: '', data: {}, headers: {}, config })
const asentar = () => new Promise((r) => setTimeout(r, 0))

describe('sesión con access token vencido', () => {
  beforeEach(() => {
    hooksMontaje.reiniciar()
    vi.stubGlobal('localStorage', almacen)
    almacen.clear()
    vi.stubGlobal('location', { href: '', pathname: '/emprendedor/pos', search: '' })
    useAuthStore.getState().login({ accessToken: VENCIDO, rol: 'EMPRENDEDOR', id: 1 })
  })
  afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); delete api.defaults.adapter })

  it('la guarda renueva antes de decidir y deja entrar', async () => {
    const refresh = vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: NUEVO } })
    const primero = pintar()
    expect(esLogin(primero)).toBe(false)
    expect(primero).not.toBe(HIJOS) // con el token vencido todavía no se muestra nada protegido
    await asentar()
    expect(pintar()).toBe(HIJOS)
    expect(refresh).toHaveBeenCalledTimes(1)
  })

  it('si el servidor rechaza la renovación, cierra la sesión y manda a login', async () => {
    vi.spyOn(axios, 'post').mockRejectedValue(rechazo(401))
    pintar()
    await asentar()
    expect(esLogin(pintar())).toBe(true)
    expect(useAuthStore.getState().token).toBeNull()
  })

  it('sin red manda a login sin borrar la sesión', async () => {
    vi.spyOn(axios, 'post').mockRejectedValue(new AxiosError('Network Error'))
    pintar()
    await asentar()
    expect(esLogin(pintar())).toBe(true)
    expect(useAuthStore.getState().token).toBe(VENCIDO)
  })

  it('si el token renovado sigue vencido para este reloj no se renueva en bucle', async () => {
    const refresh = vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: token(AHORA - 30, 2) } })
    pintar()
    await asentar()
    expect(esLogin(pintar())).toBe(true)
    await asentar()
    expect(refresh).toHaveBeenCalledTimes(1)
  })

  it('una sesión cerrada mientras se renovaba no revive', async () => {
    vi.spyOn(axios, 'post').mockImplementation(async () => {
      useAuthStore.getState().logout()
      return { data: { accessToken: NUEVO } }
    })
    pintar()
    await asentar()
    expect(useAuthStore.getState().token).toBeNull()
  })

  it('dos 401 simultáneos y la guarda comparten una sola renovación', async () => {
    // La renovación tarda lo suficiente para que los dos 401 lleguen mientras sigue en curso.
    const refresh = vi.spyOn(axios, 'post').mockImplementation(async () => {
      await new Promise((r) => setTimeout(r, 30))
      return { data: { accessToken: NUEVO } }
    })
    const adaptador: AxiosAdapter = (config) => config.headers.Authorization === `Bearer ${NUEVO}`
      ? Promise.resolve({ data: {}, status: 200, statusText: 'OK', headers: {}, config })
      : Promise.reject(new AxiosError('x', 'ERR', config, null, { status: 401, statusText: '', data: {}, headers: {}, config }))
    api.defaults.adapter = adaptador
    pintar()
    await Promise.all([api.get('/a'), api.get('/b')])
    expect(refresh).toHaveBeenCalledTimes(1)
  })

  describe('otra pestaña cambió la sesión guardada', () => {
    const SOPORTE = token(AHORA + 900, 7)
    const DE_OTRA_CUENTA = token(AHORA + 900, 2)
    const guardar = (state: object) => {
      const texto = JSON.stringify({ state, version: 0 })
      almacen.setItem('hotclick-auth', texto)
      return texto
    }
    const sesionSoporte = () => ({
      token: SOPORTE, userId: 1, userRole: 'EMPRENDEDOR', empresaId: 7, impersonando: true,
      impersonacionModo: 'LECTURA', adminOriginal: { token: VENCIDO, userId: 1, userRole: 'ADMIN' },
    })
    const otraCuenta = () => ({ token: DE_OTRA_CUENTA, userId: 2, userRole: 'EMPRENDEDOR', empresaId: 9, impersonando: false })

    it('soporte en la otra pestaña: no renueva ni pisa la sesión de soporte', async () => {
      useAuthStore.getState().login({ accessToken: VENCIDO, rol: 'ADMIN', id: 1 })
      const guardado = guardar(sesionSoporte())
      const refresh = vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: NUEVO } })
      pintar()
      await asentar()
      expect(refresh).not.toHaveBeenCalled()
      expect(almacen.getItem('hotclick-auth')).toBe(guardado)
      expect(useAuthStore.getState()).toMatchObject({ token: SOPORTE, impersonando: true, empresaId: 7 })
      expect(pintar()).toBe(HIJOS)
    })

    it('otra cuenta en la otra pestaña: toma esa sesión entera, sin mezclarla', async () => {
      const guardado = guardar(otraCuenta())
      const refresh = vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: NUEVO } })
      pintar()
      await asentar()
      expect(refresh).not.toHaveBeenCalled()
      expect(almacen.getItem('hotclick-auth')).toBe(guardado)
      expect(useAuthStore.getState()).toMatchObject({ token: DE_OTRA_CUENTA, userId: 2, empresaId: 9 })
    })

    it.each([
      ['respondió bien', async () => ({ data: { accessToken: NUEVO } })],
      ['fue rechazada', async () => { throw rechazo(401) }],
    ])('cambio mientras se renovaba y la renovación %s: ni escribe ni cierra', async (_caso, respuesta) => {
      let guardado = ''
      vi.spyOn(axios, 'post').mockImplementation(async () => {
        guardado = guardar(otraCuenta())
        return respuesta()
      })
      pintar()
      await asentar()
      expect(almacen.getItem('hotclick-auth')).toBe(guardado)
      expect(useAuthStore.getState()).toMatchObject({ token: DE_OTRA_CUENTA, userId: 2 })
    })

    it('interceptor: otra cuenta durante la renovación no se pisa ni se repite la petición', async () => {
      let guardado = ''
      vi.spyOn(axios, 'post').mockImplementation(async () => {
        guardado = guardar(otraCuenta())
        return { data: { accessToken: NUEVO } }
      })
      const adaptador = vi.fn<AxiosAdapter>((config) => Promise.reject(rechazoDe(config)))
      api.defaults.adapter = adaptador
      await expect(api.post('/a')).rejects.toBeTruthy()
      expect(almacen.getItem('hotclick-auth')).toBe(guardado)
      expect(adaptador).toHaveBeenCalledTimes(1)
    })

    it('interceptor: si la otra pestaña renovó la misma sesión, repite con el token guardado', async () => {
      const DE_LA_OTRA = token(AHORA + 900, 5)
      vi.spyOn(axios, 'post').mockImplementation(async () => {
        const { state } = JSON.parse(almacen.getItem('hotclick-auth') as string) as { state: object }
        guardar({ ...state, token: DE_LA_OTRA })
        return { data: { accessToken: NUEVO } }
      })
      api.defaults.adapter = (config) => config.headers.Authorization === `Bearer ${DE_LA_OTRA}`
        ? Promise.resolve({ data: 'ok', status: 200, statusText: 'OK', headers: {}, config })
        : Promise.reject(rechazoDe(config))
      await expect(api.get('/a')).resolves.toMatchObject({ data: 'ok' })
    })
  })

  it('interceptor: una sesión cerrada mientras se renovaba no revive', async () => {
    vi.spyOn(axios, 'post').mockImplementation(async () => {
      useAuthStore.getState().logout()
      return { data: { accessToken: NUEVO } }
    })
    api.defaults.adapter = (config) => Promise.reject(rechazoDe(config))
    await expect(api.get('/a')).rejects.toBeTruthy()
    expect(useAuthStore.getState().token).toBeNull()
  })

  it('soporte vencido: renueva al ADMIN y vuelve a /plataforma', async () => {
    useAuthStore.getState().login({ accessToken: NUEVO, rol: 'ADMIN', id: 1 })
    useAuthStore.getState().impersonar({ accessToken: VENCIDO, rol: 'EMPRENDEDOR', empresaId: 7 })
    vi.spyOn(axios, 'post').mockResolvedValue({ data: { accessToken: token(AHORA + 900, 3) } })
    pintar()
    await asentar()
    expect(useAuthStore.getState()).toMatchObject({ impersonando: false, userRole: 'ADMIN' })
    expect(globalThis.location.href).toBe('/plataforma')
  })
})
