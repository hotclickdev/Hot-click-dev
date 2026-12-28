import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it, vi } from 'vitest'
import CuentaOpiniones from './CuentaOpiniones'

/** Comodidad táctil en «Mis opiniones»: objetivos de 44 px y texto de al menos 12 px en celular. */

vi.mock('@/components/ui/Toast', () => ({ useToast: () => vi.fn() }))
vi.mock('@/services/testimonioService', () => ({ testimonioService: {} }))
vi.mock('../useImageUpload', () => ({
  default: () => ({ imagenUrl: null, uploading: false, preview: 'data:image/png;base64,x', reset: () => {}, handleFile: () => {} }),
}))

const porOpinar = [
  { productoId: 7, nombre: 'Taza azul', imagenUrl: null, pedidoId: 3, resenasEnviadas: 0 },
  { productoId: 8, nombre: 'Termo', imagenUrl: null, pedidoId: 3, resenasEnviadas: 0 },
]
const html = renderToStaticMarkup(
  createElement(CuentaOpiniones, { porOpinar, pedidos: [], opiniones: [], onEnviada: () => {} }),
)

const atributosDe = (etiqueta: string, atributo: string): string[] =>
  [...html.matchAll(new RegExp(`<${etiqueta}[^>]*\\s${atributo}="([^"]*)"`, 'g'))].map((m) => m[1])
const claseDe = (tag: string): string => /\sclass="([^"]*)"/.exec(tag)?.[1] ?? ''
const botonesEstrella = (): string[] => [...html.matchAll(/<button[^>]*role="radio"[^>]*>/g)].map((m) => m[0])

/** Tamaños Tailwind de esta pantalla en px (1 unidad = 0.25 rem = 4 px); cada prueba exige la utilidad en el DOM. */
const utilAPx: Record<string, number> = { 'size-11': 44, 'gap-1': 4, 'px-4': 16, 'p-[14px]': 14 }
const pxDe = (clase: string, util: string): number => {
  expect(clase).toContain(util)
  return utilAPx[util]
}

describe('CuentaOpiniones táctil', () => {
  it('las estrellas para calificar tienen 44 px de área de toque sin agrandar el dibujo', () => {
    const botones = botonesEstrella()
    expect(botones).toHaveLength(5)
    for (const boton of botones) {
      expect(boton).toContain('aria-checked')
      expect(claseDe(boton)).toContain('size-11')
    }
    expect(html).toContain('width="32" height="32"')
  })

  it('las cinco estrellas caben a 320 px dentro de la tarjeta', () => {
    const grupo = claseDe(/<div[^>]*role="radiogroup"[^>]*>/.exec(html)?.[0] ?? '')
    const articulo = atributosDe('article', 'class').find((c) => c.includes('p-[14px]')) ?? ''
    const seccion = atributosDe('section', 'class').find((c) => c.includes('px-4')) ?? ''
    const anchoEstrellas = 5 * pxDe(claseDe(botonesEstrella()[0]), 'size-11') + 4 * pxDe(grupo, 'gap-1')
    const tarjeta = 320 - 2 * pxDe(seccion, 'px-4') - 2 * pxDe(articulo, 'p-[14px]')
    expect(anchoEstrellas).toBeLessThanOrEqual(tarjeta)
  })

  it('el botón de estrellas que abre el formulario mide 44 px de alto', () => {
    expect(atributosDe('button', 'class').some((c) => c.includes('min-h-11') && c.includes('gap-1'))).toBe(true)
  })

  it('el campo de comentario usa 16 px en celular y 13 px desde lg', () => {
    const clase = atributosDe('textarea', 'class')[0] ?? ''
    expect(clase).toContain('text-base')
    expect(clase).toContain('lg:text-[13px]')
  })

  it('«Agregar foto» muestra el foco del teclado y mide 44 px de alto', () => {
    const etiqueta = atributosDe('label', 'class').find((c) => c.includes('min-h-11')) ?? ''
    expect(etiqueta).toContain('has-[:focus-visible]:ring-2')
  })

  it('«Quitar foto» mide 44 px de alto', () => {
    expect(atributosDe('button', 'class').some((c) => c.includes('min-h-11') && c.includes('font-semibold'))).toBe(true)
  })

  it('no queda texto menor a 12 px', () => {
    expect(html).not.toMatch(/text-\[1[01]px\]/)
  })
})
