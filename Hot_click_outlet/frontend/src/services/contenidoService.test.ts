import { afterEach, describe, expect, it } from 'vitest'
import { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios'
import api from '@/services/api'
import { clasificarErrorContenido } from '@/features/contenido/contenidoErrores'
import { contenidoAdminService, contenidoService, datosDe } from '@/services/contenidoService'

type Llamada = InternalAxiosRequestConfig
const llamadas: Llamada[] = []

function responder(status: number, cuerpo: unknown): AxiosAdapter {
  return (config) => {
    llamadas.push(config)
    const respuesta = { status, statusText: '', data: cuerpo, headers: {}, config }
    if (status >= 400) return Promise.reject(new AxiosError('fallo', 'ERR_BAD_REQUEST', config, null, respuesta))
    return Promise.resolve(respuesta)
  }
}

afterEach(() => { delete api.defaults.adapter; llamadas.length = 0 })

describe('contenidoService', () => {
  it('lista con page y size y devuelve la página sin el envoltorio', async () => {
    api.defaults.adapter = responder(200, { success: true, data: { items: [{ id: 1 }], total: 1, page: 0, totalPages: 1 }, timestamp: 't' })
    const p = await contenidoService.listar(0, 20)
    expect(p.items).toHaveLength(1)
    expect(llamadas[0].url).toBe('/vendedor/contenido')
    expect(llamadas[0].params).toEqual({ page: 0, size: 20 })
  })

  it('publicar devuelve el estado resultante (PUBLICADO o EN_REVISION)', async () => {
    api.defaults.adapter = responder(200, { success: true, message: 'En revisión, te avisamos', data: { id: 7, estado: 'EN_REVISION' } })
    const c = await contenidoService.publicar(7)
    expect(c.estado).toBe('EN_REVISION')
    expect(llamadas[0].method).toBe('post')
    expect(llamadas[0].url).toBe('/vendedor/contenido/7/publicar')
  })

  it('subirImagen manda el archivo en multipart como "file"', async () => {
    api.defaults.adapter = responder(200, { success: true, data: { url: '/u/1.jpg', enRevision: true, estado: 'EN_REVISION' } })
    const r = await contenidoService.subirImagen(new File(['x'], 'a.jpg', { type: 'image/jpeg' }))
    expect(r).toEqual({ url: '/u/1.jpg', enRevision: true, estado: 'EN_REVISION' })
    const fd = llamadas[0].data as FormData
    expect(fd.get('file')).toBeInstanceOf(File)
    expect(llamadas[0].url).toBe('/vendedor/contenido/imagen')
  })

  it('subirVideo usa un timeout largo y reporta el progreso en porcentaje', async () => {
    const adaptador: AxiosAdapter = (config) => {
      llamadas.push(config)
      config.onUploadProgress?.({ loaded: 50, total: 200 } as never)
      config.onUploadProgress?.({ loaded: 200, total: 200 } as never)
      return Promise.resolve({
        status: 200, statusText: '', headers: {}, config,
        data: { success: true, data: { videoClave: 'k', videoUrl: null, posterUrl: null, enRevision: true, duracionSegundos: 9 } },
      })
    }
    api.defaults.adapter = adaptador
    const avances: number[] = []
    const v = await contenidoService.subirVideo(new File(['x'], 'v.mp4', { type: 'video/mp4' }), (n) => avances.push(n))
    expect(avances).toEqual([25, 100])
    expect(v.videoClave).toBe('k')
    expect(llamadas[0].timeout).toBeGreaterThan(60_000)
  })

  it('datosDe acepta el envoltorio crudo y el dato ya desenvuelto', () => {
    expect(datosDe<{ a: number }>({ success: true, data: { a: 1 } })).toEqual({ a: 1 })
    expect(datosDe<{ a: number }>({ a: 2 })).toEqual({ a: 2 })
  })

  it('admin: lista por estado y rechaza con motivo', async () => {
    api.defaults.adapter = responder(200, { success: true, data: { conteos: {}, total: 0, items: [] } })
    await contenidoAdminService.listar('EN_REVISION', 0, 20)
    expect(llamadas[0].url).toBe('/admin/contenido')
    expect(llamadas[0].params).toEqual({ estado: 'EN_REVISION', page: 0, size: 20 })
    await contenidoAdminService.aprobar(3, '2026-12-04T10:00:00Z')
    expect(llamadas[1].url).toBe('/admin/contenido/3/aprobar')
    expect(llamadas[1].method).toBe('put')
    expect(JSON.parse(String(llamadas[1].data))).toEqual({ actualizadoEn: '2026-12-04T10:00:00Z' })
    await contenidoAdminService.rechazar(3, 'Tiene precios encima')
    expect(llamadas[2].url).toBe('/admin/contenido/3/rechazar')
    expect(JSON.parse(String(llamadas[2].data))).toEqual({ motivo: 'Tiene precios encima' })
  })
})

describe('errores de subida llegando por axios', () => {
  it('rechazo por texto superpuesto: conserva el mensaje del backend tal cual', async () => {
    const mensaje = 'Subí la foto sin textos, precios ni marcas de agua encima'
    api.defaults.adapter = responder(400, { success: false, message: mensaje, data: { codigo: 'TEXTO_SUPERPUESTO', rechazado: true } })
    const err = await contenidoService.subirImagen(new File(['x'], 'a.jpg')).catch((e: unknown) => e)
    expect(clasificarErrorContenido(err)).toEqual({ categoria: 'RECHAZO', mensaje, codigo: 'TEXTO_SUPERPUESTO' })
  })

  it('503 VIDEO_NO_DISPONIBLE sugiere pegar un enlace', async () => {
    api.defaults.adapter = responder(503, { success: false, message: 'No disponible', data: { codigo: 'VIDEO_NO_DISPONIBLE' } })
    const err = await contenidoService.subirVideo(new File(['x'], 'v.mp4')).catch((e: unknown) => e)
    expect(clasificarErrorContenido(err).categoria).toBe('VIDEO_NO_DISPONIBLE')
  })
})
