import { afterEach, describe, expect, it } from 'vitest'
import { AxiosError, type AxiosAdapter } from 'axios'
import api from '@/services/api'
import { servicioService } from '@/services/servicioService'
import { garantiaService } from '@/services/garantiaService'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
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
    expect(conFallo.vista).toBe('lista')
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

describe('mis solicitudes: los textos del aviso existen y la red falla de verdad', () => {
  it('common.error y common.retry existen en es, en y pt', () => {
    for (const locale of [es, en, pt]) {
      const common = (locale as { common: Record<string, string> }).common
      expect(common.error).toBeTruthy()
      expect(common.retry).toBeTruthy()
    }
  })

  it('la carga real de búsquedas rechaza con error de red y la vista pide reintento', async () => {
    api.defaults.adapter = sinRed
    const fallo = await servicioService.misSolicitudes().then(() => null, (e: unknown) => e)
    expect((fallo as { code?: string }).code).toBe('ERR_NETWORK')
    const d = vistaMisSolicitudes(con({ errorBusquedas: true, datosBusquedas: false, sinBusquedas: true }))
    expect(d.vista).toBe('error')
    expect(d.fallos).toEqual(['busquedas'])
  })

  it('las garantías también fallan sin red y su pestaña pide su propio reintento', async () => {
    api.defaults.adapter = sinRed
    const fallo = await garantiaService.misSolicitudes().then(() => null, (e: unknown) => e)
    expect((fallo as { code?: string }).code).toBe('ERR_NETWORK')
    const d = vistaMisSolicitudes(con({ tab: 'garantias', errorGarantias: true, datosGarantias: false, sinGarantias: true }))
    expect(d.vista).toBe('error')
    expect(d.fallos).toEqual(['garantias'])
  })
})
