import { beforeEach, describe, expect, it, vi } from 'vitest'

let get = vi.fn()
vi.mock('./api', () => ({ default: { get: (...a: unknown[]) => get(...a) } }))

import { abrirSobre, contenidoPublicoService, esNoEncontrado, normalizarContenido } from './contenidoPublicoService'

const crudo = {
  id: 7, tipo: 'CONSEJO', titulo: 'Cómo armamos el café', intro: 'Intro', pasos: ['Uno', '', 3, 'Dos'],
  imagenes: ['https://x.test/a.jpg'], videoUrl: null, videoArchivoUrl: '/v/a.mp4', posterUrl: '',
  vistas: 12, publicadoEn: '2026-12-01T10:00:00',
  tienda: { slug: 'cafe', nombre: 'Café Sol', logoUrl: null, categoriaNegocio: 'Comida', estiloTienda: 'calido' },
  productos: [{ id: 1, nombre: 'Molido', precio: 5000, imagenUrl: null }, { id: 'x', nombre: 'roto', precio: 1 }],
}

const errorHttp = (status: number) => Object.assign(new Error(`HTTP ${status}`), { response: { status } })

describe('contenidoPublicoService', () => {
  beforeEach(() => { get = vi.fn() })

  it('abre el sobre {success, message, data} y tolera el cuerpo ya abierto', () => {
    expect(abrirSobre({ success: true, message: 'ok', data: { a: 1 } })).toEqual({ a: 1 })
    expect(abrirSobre({ a: 1 })).toEqual({ a: 1 })
  })

  it('normaliza el ítem: pasos solo con texto, productos válidos y vacíos como null', () => {
    const c = normalizarContenido(crudo)
    expect(c?.pasos).toEqual(['Uno', 'Dos'])
    expect(c?.posterUrl).toBeNull()
    expect(c?.productos).toHaveLength(1)
    expect(c?.tienda.categoriaNegocio).toBe('Comida')
  })

  it('descarta ítems sin id o sin título y deja el texto del vendedor tal cual (texto plano)', () => {
    expect(normalizarContenido({ titulo: 'sin id' })).toBeNull()
    expect(normalizarContenido({ id: 1, titulo: '  ' })).toBeNull()
    expect(normalizarContenido({ id: 1, titulo: '<img src=x onerror=alert(1)>' })?.titulo).toBe('<img src=x onerror=alert(1)>')
  })

  it('listar manda solo los parámetros con valor y devuelve la página', async () => {
    get.mockResolvedValue({ data: { success: true, data: { items: [crudo], total: 1, page: 0, totalPages: 1 } } })
    const pag = await contenidoPublicoService.listar({ tipo: 'CONSEJO', grupo: '', page: 2, size: 6 })
    expect(get).toHaveBeenCalledWith('/public/contenido', { params: { tipo: 'CONSEJO', page: 2, size: 6 } })
    expect(pag?.items[0].id).toBe(7)
    expect(pag?.totalPages).toBe(1)
  })

  it('con el interruptor del servidor apagado (404) devuelve null sin lanzar', async () => {
    get = vi.fn().mockRejectedValue(errorHttp(404))
    expect(await contenidoPublicoService.listar()).toBeNull()
    expect(await contenidoPublicoService.obtener(3)).toBeNull()
    expect(await contenidoPublicoService.porTienda('cafe')).toBeNull()
  })

  it('otros errores sí se propagan', async () => {
    get = vi.fn().mockRejectedValue(errorHttp(500))
    await expect(contenidoPublicoService.listar()).rejects.toBeDefined()
    expect(esNoEncontrado({ response: { status: 500 } })).toBe(false)
  })

  it('obtener y porTienda usan las rutas del contrato', async () => {
    get.mockResolvedValue({ data: { success: true, data: crudo } })
    expect((await contenidoPublicoService.obtener(7))?.titulo).toBe('Cómo armamos el café')
    expect(get).toHaveBeenCalledWith('/public/contenido/7', { params: {} })
    get.mockResolvedValue({ data: { items: [], total: 0, page: 0, totalPages: 0 } })
    await contenidoPublicoService.porTienda('cafe sol', { page: 1, size: 4 })
    expect(get).toHaveBeenLastCalledWith('/tienda/cafe%20sol/contenido', { params: { page: 1, size: 4 } })
  })
})
