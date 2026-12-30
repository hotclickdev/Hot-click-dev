import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { testimonioService } from '@/services/testimonioService'
import StarPicker from './StarPicker'
import TestimonioCard, { enviarResena, FotoSubida } from './TestimonioCard'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (k: string, o?: { count?: number }) => (o && typeof o.count === 'number' ? `${k} ${o.count}` : k) }),
}))

vi.mock('@/services/testimonioService', () => ({
  testimonioService: {
    subirImagen: vi.fn(),
    crearResena: vi.fn(() => Promise.resolve({})),
    crearTestimonio: vi.fn(() => Promise.resolve({})),
  },
}))

const aqui = dirname(fileURLToPath(import.meta.url))
const fuente = (f: string) => readFileSync(resolve(aqui, f), 'utf8')

const producto = { productoId: '12', nombre: 'Arreglo floral' }

beforeEach(() => {
  vi.mocked(testimonioService.crearResena).mockClear()
  vi.mocked(testimonioService.crearTestimonio).mockClear()
})

describe('envío de reseña desde Servicios', () => {
  it('llama a crearResena con productoId numérico, comentario recortado, calificación e imagenUrl', async () => {
    await enviarResena(producto, '  Muy bonito  ', 4, '')
    expect(testimonioService.crearResena).toHaveBeenCalledWith({
      productoId: 12,
      comentario: 'Muy bonito',
      calificacion: 4,
      imagenUrl: null,
    })
  })

  it('cuando hay foto viaja la url', async () => {
    await enviarResena(producto, 'Hermoso', 5, 'https://cdn.example.com/foto.jpg')
    expect(testimonioService.crearResena).toHaveBeenCalledWith(
      expect.objectContaining({ imagenUrl: 'https://cdn.example.com/foto.jpg' }),
    )
  })

  it('sin productoId no envía NaN al servicio', async () => {
    await expect(enviarResena({ nombre: 'Arreglo floral' }, 'ok', 4, '')).rejects.toThrow()
    expect(testimonioService.crearResena).not.toHaveBeenCalled()
  })

  it('no usa crearTestimonio ni un método crear inexistente', async () => {
    await enviarResena(producto, 'ok', 3, '')
    expect(testimonioService.crearTestimonio).not.toHaveBeenCalled()
    expect('crear' in testimonioService).toBe(false)
    const src = fuente('./TestimonioCard.tsx')
    expect(src).toContain('crearResena')
    expect(src).toContain('Number(p.productoId)')
    expect(src).not.toContain('as unknown as { crear')
  })
})

describe('StarPicker accesible', () => {
  const render = (value: number) => renderToStaticMarkup(createElement(StarPicker, { value, onChange: () => undefined }))

  it('el grupo y cada estrella tienen sus roles y estado', () => {
    const html = render(3)
    expect(html).toContain('role="radiogroup"')
    expect(html.split('role="radio"').length - 1).toBe(5)
    expect(html.split('aria-checked="true"').length - 1).toBe(1)
    expect(html.split('aria-checked="false"').length - 1).toBe(4)
  })

  it('cada estrella se nombra con la clave calificacionDe y su count', () => {
    const html = render(2)
    for (let s = 1; s <= 5; s++) expect(html).toContain(`aria-label="cuenta.opiniones.calificacionDe ${s}"`)
  })

  it('cada estrella renderizada ocupa 44 px', () => {
    const radios = render(0).split('role="radio"').slice(1)
    expect(radios.length).toBe(5)
    for (const radio of radios) expect(radio).toContain('size-11')
  })
})

describe('áreas de toque y tamaños en la tarjeta', () => {
  const tarjeta = renderToStaticMarkup(createElement(TestimonioCard, { p: producto, abiertoInicial: true }))

  it('la tarjeta abierta renderiza las 5 estrellas con área de 44 px', () => {
    const radios = tarjeta.split('role="radio"').slice(1)
    expect(radios.length).toBe(5)
    for (const radio of radios) expect(radio).toContain('size-11')
  })

  it('el botón «Foto» de la tarjeta mide 12 px', () => {
    const trozo = tarjeta.split('<button').find(t => t.includes('serviciosPage.resena.foto'))
    expect(trozo).toContain('text-[12px]')
  })

  it('quitar foto se nombra por aria-label y su área de toque cubre la esquina', () => {
    const html = renderToStaticMarkup(createElement(FotoSubida, { url: 'https://cdn.example.com/foto.jpg', onQuitar: () => undefined }))
    const boton = html.split('<button').find(t => t.includes('serviciosPage.resena.quitarFoto'))
    expect(boton).toContain('aria-label="serviciosPage.resena.quitarFoto"')
    expect(boton).toContain('right-3 top-3')
    expect(boton).toContain('after:-inset-3')
    expect(fuente('./TestimonioCard.tsx')).toContain('<FotoSubida')
  })
})
