import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { Archivo, cargarPerfil, imagenesDesdePerfil, rutaTiendaPanel, type ImagenesNegocio } from './DatosNegocioPage'
import { formConExtrasOffline, type FormNegocio } from './datosNegocioHelpers'

const perfil = vi.hoisted(() => ({ getPerfil: vi.fn() }))
vi.mock('@/services/empresaService', () => ({ empresaService: { getPerfil: perfil.getPerfil, updatePerfil: vi.fn() } }))

function pintar(archivo: ReturnType<typeof createElement>) {
  return renderToStaticMarkup(createElement(MemoryRouter, { initialEntries: ['/pyme/datos'] }, archivo))
}

describe('Datos del negocio: logo y banner reales', () => {
  it('sin imágenes muestra que faltan y ofrece enlace táctil a la tienda editable', () => {
    const html = pintar(createElement(Archivo, {
      etiqueta: 'Logo del negocio',
      subido: false,
      textoFalta: 'Todavía no subiste un logo',
      textoSubido: 'Ya subiste tu logo',
      rutaTienda: '/pyme/tienda',
    }))
    expect(html).toContain('Todavía no subiste un logo')
    expect(html).not.toContain('Ya subiste tu logo')
    expect(html).toMatch(/<a[^>]*class="[^"]*min-h-11[^"]*"[^>]*href="\/pyme\/tienda"/)
    expect(html).toContain('Subir en Tienda')
  })

  it('con imagen subida no muestra el texto de falta y enlaza para cambiarla', () => {
    const html = pintar(createElement(Archivo, {
      etiqueta: 'Banner de portada',
      subido: true,
      textoFalta: 'Todavía no subiste un banner',
      textoSubido: 'Ya subiste tu banner',
      rutaTienda: '/negocio-plus/tienda',
    }))
    expect(html).toContain('Ya subiste tu banner')
    expect(html).not.toContain('Todavía no subiste un banner')
    expect(html).toMatch(/<a[^>]*class="[^"]*min-h-11[^"]*"[^>]*href="\/negocio-plus\/tienda"/)
    expect(html).toContain('Cambiar en Tienda')
  })

  it('deriva la ruta de Tienda según el panel de volverA o del pathname', () => {
    expect(rutaTiendaPanel('/emprendedor/apariencia', '/emprendedor/apariencia')).toBe('/emprendedor/tienda')
    expect(rutaTiendaPanel('/pyme/datos?tab=negocio', '/pyme/datos')).toBe('/pyme/tienda')
    expect(rutaTiendaPanel('/negocio-plus/', '/pyme/datos')).toBe('/negocio-plus/tienda')
    expect(rutaTiendaPanel('/otro', '/pyme/datos')).toBe('/pyme/tienda')
  })

  it('detecta logo y portada reales desde el perfil', () => {
    expect(imagenesDesdePerfil({ logoUrl: 'https://cdn.example/logo.png', ogImagenUrl: 'https://cdn.example/portada.png' }))
      .toEqual({ logo: true, portada: true })
    expect(imagenesDesdePerfil({ logoUrl: '  ', ogImagenUrl: null })).toEqual({ logo: false, portada: false })
    expect(imagenesDesdePerfil(null)).toEqual({ logo: false, portada: false })
  })

  it('cargarPerfil actualiza logo y portada según logoUrl y ogImagenUrl', async () => {
    perfil.getPerfil.mockResolvedValueOnce({
      data: { id: 7, nombreComercial: 'Taller', logoUrl: 'https://cdn.example/logo.png', ogImagenUrl: '' },
    })
    const setForm = vi.fn<(f: FormNegocio) => void>()
    const setDescRaw = vi.fn<(v: string) => void>()
    const setCargando = vi.fn<(v: boolean) => void>()
    const toast = vi.fn() as unknown as Parameters<typeof cargarPerfil>[3]
    const setEstilo = vi.fn<(v: string) => void>()
    const setImagenes = vi.fn<(v: ImagenesNegocio) => void>()

    await cargarPerfil(setForm, setDescRaw, setCargando, toast, setEstilo, setImagenes)

    expect(setImagenes).toHaveBeenCalledWith({ logo: true, portada: false })
    expect(setCargando).toHaveBeenCalledWith(false)

    setImagenes.mockClear()
    perfil.getPerfil.mockRejectedValueOnce(new Error('sin red'))
    await cargarPerfil(setForm, setDescRaw, setCargando, toast, setEstilo, setImagenes)
    expect(setImagenes).toHaveBeenCalledWith({ logo: false, portada: false })
    expect(setForm).toHaveBeenLastCalledWith(formConExtrasOffline())
  })
})
