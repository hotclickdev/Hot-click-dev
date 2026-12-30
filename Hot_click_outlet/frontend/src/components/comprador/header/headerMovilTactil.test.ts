import { afterEach, describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import i18n from '@/i18n'
import HeaderMovil from '@/components/comprador/header/HeaderMovil'

/** Dibuja el encabezado móvil con los envoltorios que necesita (pedido, i18n y enrutador). */
function dibujar(url = '/') {
  return renderToStaticMarkup(
    createElement(QueryClientProvider, { client: new QueryClient() },
      createElement(I18nextProvider, { i18n },
        createElement(StaticRouter, { location: url }, createElement(HeaderMovil, { onBuscarConFoto: () => {} })))),
  )
}

/** Etiqueta completa de la cámara (única con bg-hc-n-0 y shrink-0) y del botón de búsqueda (flex-1). */
function clasesBuscador(html: string) {
  const botones = html.match(/<button[^>]*>/g) ?? []
  return {
    camara: botones.find((b) => b.includes('bg-hc-n-0') && b.includes('shrink-0')) ?? '',
    buscar: botones.find((b) => b.includes('flex-1') && b.includes('text-left')) ?? '',
  }
}

/** Buscador y cámara del encabezado móvil sin asistente: se ven igual pero se tocan en 44 px. */
describe('área táctil de 44 px del buscador y la cámara del encabezado móvil', () => {
  afterEach(async () => { vi.unstubAllEnvs(); await i18n.changeLanguage('es') })

  it('sin asistente la cámara se ve de 36 px (size-9) pero su área táctil es de 44×44 (after:size-11)', () => {
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', '')
    const { camara } = clasesBuscador(dibujar('/categorias'))
    expect(camara).toContain('size-9')
    expect(camara).toContain('relative')
    expect(camara).toContain('after:absolute')
    expect(camara).toContain('after:size-11')
    expect(camara).toContain('after:left-1/2')
    expect(camara).toContain('after:top-1/2')
  })

  it('sin asistente el botón de búsqueda toca en 44 px de alto (after:h-11) sin cambiar lo que se ve', () => {
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', '')
    const { buscar } = clasesBuscador(dibujar('/categorias'))
    expect(buscar).toContain('flex-1')
    expect(buscar).toContain('relative')
    expect(buscar).toContain('after:h-11')
    expect(buscar).toContain('after:w-full')
    expect(buscar).not.toContain('min-h-11')
  })

  it('las áreas extendidas de los dos botones vecinos no se montan una sobre otra', () => {
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', '')
    const html = dibujar('/categorias')
    const { camara, buscar } = clasesBuscador(html)
    // La cámara extiende (44−36)/2 = 4 px por lado y el hueco entre botones es de 10 px.
    expect(camara).toContain('size-9')
    expect(camara).toContain('after:size-11')
    expect((44 - 36) / 2).toBeLessThan(10)
    expect(html).toContain('gap-[10px]')
    // El after del buscador cubre solo el ancho de su propio botón, nunca el de la cámara.
    expect(buscar).toContain('after:w-full')
    expect(buscar).not.toContain('after:size-11')
  })

  it('el encabezado mide lo mismo que antes: la caja del buscador conserva su relleno y la cámara su tamaño', () => {
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', '')
    expect(dibujar('/categorias')).toContain('py-[6px] pl-[14px] pr-[6px]')
    expect(clasesBuscador(dibujar('/categorias')).camara).toContain('size-9')
  })

  it('el encabezado clásico (sin navegación V2) recibe el mismo arreglo, porque usa BuscadorMovil', () => {
    vi.stubEnv('VITE_FF_NAVEGACION_V2', 'false')
    const { camara, buscar } = clasesBuscador(dibujar('/'))
    expect(camara).toContain('size-9')
    expect(camara).toContain('after:size-11')
    expect(buscar).toContain('after:h-11')
    expect(buscar).toContain('after:w-full')
  })

  it('con asistente (V3 encendida) nada cambia: buscador y cámara ya miden 44 px sin after', () => {
    vi.stubEnv('VITE_FF_ENCONTRAR_V3', 'true')
    const { camara, buscar } = clasesBuscador(dibujar('/'))
    expect(camara).toContain('size-11 rounded-[12px]')
    expect(camara).not.toContain('after:')
    expect(buscar).toContain('min-h-11')
    expect(buscar).not.toContain('after:')
  })
})
