import { afterEach, describe, expect, it } from 'vitest'
import { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios'
import api from '@/services/api'
import i18n from '@/i18n'
import { escucharAvisos, type AvisoGlobal } from '@/utils/avisosGlobales'
import {
  CODIGO_IMPERSONACION_SOLO_LECTURA,
  esErrorSoloLecturaImpersonacion,
  mensajeAvisoSoloLecturaImpersonacion,
} from '@/utils/avisoSoloLecturaImpersonacion'

const MSG_SERVIDOR = 'Modo solo lectura: estás viendo este negocio como soporte. Para hacer cambios, habilitá el modo escritura con un motivo.'

function error403(data: unknown): AxiosError {
  const config = { headers: {} } as InternalAxiosRequestConfig
  return new AxiosError('Forbidden', 'ERR_BAD_REQUEST', config, null, {
    status: 403, statusText: 'Forbidden', data, headers: {}, config,
  })
}

const adaptador403 = (data: unknown): AxiosAdapter => (config) =>
  Promise.reject(new AxiosError('Forbidden', 'ERR_BAD_REQUEST', config, null, {
    status: 403, statusText: 'Forbidden', data, headers: {}, config,
  }))

afterEach(() => {
  delete api.defaults.adapter
  void i18n.changeLanguage('es')
})

describe('aviso de solo lectura al impersonar', () => {
  it('reconoce solo el 403 con code IMPERSONACION_SOLO_LECTURA', () => {
    const err = error403({ success: false, code: CODIGO_IMPERSONACION_SOLO_LECTURA, message: MSG_SERVIDOR })
    expect(esErrorSoloLecturaImpersonacion(err)).toBe(true)
    expect(esErrorSoloLecturaImpersonacion(error403({ code: CODIGO_IMPERSONACION_SOLO_LECTURA }))).toBe(true)
    expect(esErrorSoloLecturaImpersonacion(error403({ data: { code: CODIGO_IMPERSONACION_SOLO_LECTURA } }))).toBe(true)
    expect(esErrorSoloLecturaImpersonacion(error403({ code: 'OTRO' }))).toBe(false)
    expect(esErrorSoloLecturaImpersonacion({ response: { status: 400, data: { code: CODIGO_IMPERSONACION_SOLO_LECTURA } } })).toBe(false)
    expect(esErrorSoloLecturaImpersonacion(new Error('red'))).toBe(false)
  })

  it('junta el mensaje del servidor con cómo habilitar la escritura en es/en/pt', async () => {
    const err = error403({ success: false, code: CODIGO_IMPERSONACION_SOLO_LECTURA, message: MSG_SERVIDOR })
    await i18n.changeLanguage('es')
    expect(mensajeAvisoSoloLecturaImpersonacion(err)).toBe(
      `${MSG_SERVIDOR} Para habilitar la escritura, usá el botón «Habilitar cambios» de arriba.`,
    )
    await i18n.changeLanguage('en')
    expect(mensajeAvisoSoloLecturaImpersonacion(err)).toBe(
      `${MSG_SERVIDOR} To enable writing, use the “Enable changes” button above.`,
    )
    await i18n.changeLanguage('pt')
    expect(mensajeAvisoSoloLecturaImpersonacion(err)).toBe(
      `${MSG_SERVIDOR} Para habilitar a escrita, use o botão «Habilitar alterações» acima.`,
    )
  })

  it('el interceptor emite un solo aviso con el mensaje del servidor ante una escritura rechazada', async () => {
    const avisos: AvisoGlobal[] = []
    const dejarEscuchar = escucharAvisos((aviso) => avisos.push(aviso))
    api.defaults.adapter = adaptador403({
      success: false, code: CODIGO_IMPERSONACION_SOLO_LECTURA, message: MSG_SERVIDOR,
    })
    await expect(api.post('/bodegas', { nombreBodega: 'Norte' })).rejects.toMatchObject({ response: { status: 403 } })
    dejarEscuchar()
    expect(avisos).toHaveLength(1)
    expect(avisos[0].type).toBe('warning')
    expect(avisos[0].message).toContain(MSG_SERVIDOR)
    expect(avisos[0].message).toContain('«Habilitar cambios»')
  })

  it('otro 403 no emite el aviso de solo lectura', async () => {
    const avisos: AvisoGlobal[] = []
    const dejarEscuchar = escucharAvisos((aviso) => avisos.push(aviso))
    api.defaults.adapter = adaptador403({ error: 'LIMIT_REACHED', message: 'Límite de bodegas' })
    await expect(api.post('/bodegas', {})).rejects.toMatchObject({ response: { status: 403 } })
    dejarEscuchar()
    expect(avisos).toHaveLength(0)
  })
})
