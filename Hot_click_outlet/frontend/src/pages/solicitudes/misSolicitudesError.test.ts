import { afterEach, describe, expect, it, vi } from 'vitest'
import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import { AxiosError, type AxiosAdapter } from 'axios'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import i18n from '@/i18n'
import api from '@/services/api'
import { servicioService } from '@/services/servicioService'
import { garantiaService } from '@/services/garantiaService'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import MisSolicitudesVista from './MisSolicitudesVista'
import { QUERY_MIS_GARANTIAS } from './garantiasHelpers'
import { vistaMisSolicitudes, type EstadoCargaMisSolicitudes } from './vistaMisSolicitudes'

/**
 * QA «Mis solicitudes»: un fallo de conexión nunca termina en «Sin solicitudes» ni en «No encontramos esa
 * solicitud». La pestaña de garantías depende solo de garantías; la de búsquedas y el detalle, de búsquedas.
 */
const base: EstadoCargaMisSolicitudes = {
  tab: 'busquedas',
  idSolicitud: null,
  hayDetalle: false,
  cargandoBusquedas: false,
  errorBusquedas: false,
  datosBusquedas: true,
  sinBusquedas: false,
  cargandoGarantias: false,
  errorGarantias: false,
  datosGarantias: true,
  sinGarantias: false,
}

const con = (extra: Partial<EstadoCargaMisSolicitudes>): EstadoCargaMisSolicitudes => ({ ...base, ...extra })

const sinRed: AxiosAdapter = (config) => Promise.reject(new AxiosError('Network Error', AxiosError.ERR_NETWORK, config))

// zustand en SSR lee el estado inicial, así que se simula el store; MainLayout solo estorba en el HTML.
vi.mock('@/layouts/MainLayout', () => ({ default: ({ children }: { children: ReactNode }) => children }))
// Cerrar sesión (#743) usa el aviso flotante: sin este doble, montar la vista exige su proveedor.
vi.mock('@/components/ui/Toast', () => ({ useToast: () => () => {} }))
const auth = vi.hoisted(() => ({ token: 'qa.token' as string | null }))
vi.mock('@/store/authStore', () => {
  const store = Object.assign((sel: (s: typeof auth) => unknown) => sel(auth), { getState: () => auth })
  return { default: store }
})

afterEach(() => { delete api.defaults.adapter })

describe('mis solicitudes: qué muestra cada combinación', () => {
  it('mientras carga algo, cargando', () => {
    expect(vistaMisSolicitudes(con({ cargandoBusquedas: true })).vista).toBe('cargando')
    expect(vistaMisSolicitudes(con({ cargandoGarantias: true })).vista).toBe('cargando')
    expect(vistaMisSolicitudes(con({ tab: 'garantias', cargandoGarantias: true })).vista).toBe('cargando')
  })

  it('fallo de búsquedas sin datos guardados → aviso; reintenta solo búsquedas', () => {
    const d = vistaMisSolicitudes(con({ errorBusquedas: true, datosBusquedas: false, sinBusquedas: true }))
    expect(d.vista).toBe('error')
    expect(d.fallos).toEqual(['busquedas'])
  })

  it('si fallan las dos sin datos, el reintento cubre las dos', () => {
    const d = vistaMisSolicitudes(con({
      errorBusquedas: true, datosBusquedas: false, sinBusquedas: true,
      errorGarantias: true, datosGarantias: false, sinGarantias: true,
    }))
    expect(d.vista).toBe('error')
    expect(d.fallos).toEqual(['busquedas', 'garantias'])
  })

  it('con datos guardados, un fallo de actualización sigue mostrando lo que había', () => {
    expect(vistaMisSolicitudes(con({ errorBusquedas: true })).vista).toBe('lista')
    expect(vistaMisSolicitudes(con({ errorGarantias: true })).vista).toBe('lista')
  })

  it('el vacío general solo si las dos respondieron bien y sin datos', () => {
    expect(vistaMisSolicitudes(con({ sinBusquedas: true, sinGarantias: true })).vista).toBe('vacio')
    const conFallo = vistaMisSolicitudes(con({
      sinBusquedas: true, sinGarantias: true, errorGarantias: true, datosGarantias: false,
    }))
    expect(conFallo.vista).toBe('error')
    expect(conFallo.fallos).toEqual(['garantias'])
  })

  it('la pestaña de garantías solo depende de garantías, aunque búsquedas haya fallado', () => {
    expect(vistaMisSolicitudes(con({ tab: 'garantias', errorBusquedas: true, datosBusquedas: false, sinBusquedas: true })).vista).toBe('garantias')
    const d = vistaMisSolicitudes(con({ tab: 'garantias', errorGarantias: true, datosGarantias: false, sinGarantias: true }))
    expect(d.vista).toBe('error')
    expect(d.fallos).toEqual(['garantias'])
    expect(vistaMisSolicitudes(con({ tab: 'garantias', errorGarantias: true })).vista).toBe('garantias')
  })

  it('el detalle depende de búsquedas: nunca «no encontrada» con la carga fallando', () => {
    const det = { idSolicitud: '7', hayDetalle: true }
    expect(vistaMisSolicitudes(con(det)).vista).toBe('detalle')
    expect(vistaMisSolicitudes(con({ ...det, errorBusquedas: true })).vista).toBe('detalle')
    const sinDatos = vistaMisSolicitudes(con({ ...det, errorBusquedas: true, datosBusquedas: false, hayDetalle: false }))
    expect(sinDatos.vista).toBe('error')
    expect(sinDatos.fallos).toEqual(['busquedas'])
    const sinElla = vistaMisSolicitudes(con({ ...det, hayDetalle: false, errorBusquedas: true }))
    expect(sinElla.vista).toBe('error')
    expect(vistaMisSolicitudes(con({ ...det, hayDetalle: false })).vista).toBe('noEncontrada')
  })
})

const CLAVE_BUSQUEDAS = ['mis-solicitudes-servicio'] as const
const errorRed = () => new AxiosError('Network Error', AxiosError.ERR_NETWORK)
const BUSQUEDA = { id: 3, descripcion: 'Máquina de coser azul', estado: 'PENDIENTE', fechaCreacion: '2026-12-01T10:00:00Z', fotosUrls: null }

type Semilla = { clave: readonly unknown[]; error?: boolean; reintento?: boolean; datos?: unknown }

/** Cliente con las dos consultas ya sembradas: en SSR la consulta sin sembrar se vería siempre cargando. */
function clienteCon(semillas: readonly Semilla[]) {
  const cliente = new QueryClient({ defaultOptions: { queries: { retryOnMount: false } } })
  for (const s of semillas) {
    if (s.error) {
      cliente.getQueryCache().build(cliente, { queryKey: [...s.clave] }).setState({
        status: 'error', error: errorRed(), fetchStatus: s.reintento ? 'fetching' : 'idle',
      })
    } else {
      cliente.setQueryData([...s.clave], s.datos)
    }
  }
  return cliente
}

function dibujar(semillas: readonly Semilla[], url: string) {
  return renderToStaticMarkup(
    createElement(QueryClientProvider, { client: clienteCon(semillas) },
      createElement(I18nextProvider, { i18n },
        createElement(StaticRouter, { location: url }, createElement(MisSolicitudesVista)))),
  )
}

describe('mis solicitudes montada: el aviso sale del estado real de las consultas', () => {
  it('la carga de búsquedas falló sin datos → aviso con Reintentar', () => {
    const html = dibujar([
      { clave: CLAVE_BUSQUEDAS, error: true },
      { clave: QUERY_MIS_GARANTIAS, datos: [{ id: 1, productoNombre: 'Cafetera', estado: 'PENDIENTE' }] },
    ], '/servicios?vista=solicitudes')
    expect(html).toContain('role="alert"')
    expect(html).toContain(es.common.error)
    expect(html).toContain(es.common.retry)
  })

  it('la carga de garantías falló sin datos → su pestaña muestra el aviso, no su vacío', () => {
    const html = dibujar([
      { clave: CLAVE_BUSQUEDAS, datos: [BUSQUEDA] },
      { clave: QUERY_MIS_GARANTIAS, error: true },
    ], '/servicios?vista=solicitudes&tab=garantias')
    expect(html).toContain('role="alert"')
    expect(html).not.toContain(es.garantiaSolicitudes.vacio)
  })

  it('un fallo de garantías no tapa la lista de búsquedas con datos guardados', () => {
    const html = dibujar([
      { clave: CLAVE_BUSQUEDAS, datos: [BUSQUEDA] },
      { clave: QUERY_MIS_GARANTIAS, error: true },
    ], '/servicios?vista=solicitudes')
    expect(html).toContain('Máquina de coser azul')
    expect(html).not.toContain('role="alert"')
  })

  it('búsquedas respondió vacía y garantías falló sin datos → aviso, no una lista que parece vacía', () => {
    const html = dibujar([
      { clave: CLAVE_BUSQUEDAS, datos: [] },
      { clave: QUERY_MIS_GARANTIAS, error: true },
    ], '/servicios?vista=solicitudes')
    expect(html).toContain('role="alert"')
    expect(html).not.toContain(es.garantiaSolicitudes.vacio)
  })

  it('reintento de búsquedas en curso sin datos guardados → carga en vez de aviso', () => {
    const html = dibujar([
      { clave: CLAVE_BUSQUEDAS, error: true, reintento: true },
      { clave: QUERY_MIS_GARANTIAS, datos: [] },
    ], '/servicios?vista=solicitudes')
    expect(html).not.toContain('role="alert"')
    expect(html).toContain('Cargando')
  })
})

describe('mis solicitudes: los textos del aviso existen y la red falla de verdad', () => {
  it('common.error y common.retry existen en es, en y pt', () => {
    for (const locale of [es, en, pt]) {
      const common = (locale as { common: Record<string, string> }).common
      expect(common.error).toBeTruthy()
      expect(common.retry).toBeTruthy()
    }
  })

  it('el servicio de búsquedas rechaza con error de red', async () => {
    api.defaults.adapter = sinRed
    const fallo = await servicioService.misSolicitudes().then(() => null, (e: unknown) => e)
    expect((fallo as { code?: string }).code).toBe('ERR_NETWORK')
  })

  it('el servicio de garantías también rechaza con error de red', async () => {
    api.defaults.adapter = sinRed
    const fallo = await garantiaService.misSolicitudes().then(() => null, (e: unknown) => e)
    expect((fallo as { code?: string }).code).toBe('ERR_NETWORK')
  })
})
