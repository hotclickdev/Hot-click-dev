import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '@/components/ui/Toast'
import i18n from '@/i18n'
import type { AparienciaTienda } from '@/services/aparienciaTienda'
import type { Producto } from '@/types/producto'
import TiendaHomeVista, { type TiendaHomeVistaProps } from './TiendaHomeVista'

const PROPIA = 'https://hotclick-media.s3.us-east-2.amazonaws.com/tiendas/fondo.webp'
const NADA = () => undefined
const BASE: TiendaHomeVistaProps = {
  slug: 'cafe', empresa: { nombreComercial: 'Café La Loma', categoriaNegocio: 'Cafetería' }, nombre: 'Café La Loma', sobreNosotros: '', v2: false, apariencia: null,
  productos: [{ id: 1, nombre: 'Café tostado medio', precio: 5200, precioVenta: 5200, stock: 5 } as Producto], categorias: [],
  loading: false, loadError: false, catalogoNuevo: false, busquedaVacia: false, totalProductos: 1, page: 0, totalPages: 1, busqueda: '', catActiva: null, agregados: {},
  onBusqueda: NADA, onBuscar: NADA, onFiltrar: NADA, onCargar: NADA, onAgregar: NADA, onLimpiar: NADA, onReintentar: NADA,
}

function pintar(parte: Partial<TiendaHomeVistaProps>): string {
  return renderToStaticMarkup(
    createElement(I18nextProvider, { i18n }, createElement(ToastProvider, null, createElement(MemoryRouter, null,
      createElement(TiendaHomeVista, { ...BASE, ...parte })))),
  )
}
const fondo = (modo: AparienciaTienda['fondoModo'] = 'cubrir'): AparienciaTienda => ({ fondoUrl: PROPIA, fondoModo: modo })

afterEach(() => vi.unstubAllEnvs())

describe('tienda pública por defecto: fondo con imagen', () => {
  it('sin apariencia, o sin imagen, se ve como siempre (sin capa ni contenedor extra)', () => {
    vi.stubEnv('VITE_FF_TEMAS_TIENDA', 'true')
    for (const apariencia of [null, { fondoUrl: null, fondoModo: 'cubrir' as const }]) {
      const html = pintar({ apariencia })
      expect(html).not.toContain('hc-fondo-tienda')
      expect(html).not.toContain('isolate')
      expect(html).not.toContain('data-fondo')
      expect(html).toContain('Café tostado medio')
    }
  })

  it('con imagen y el interruptor encendido pinta el fondo con velo, detrás del contenido', () => {
    vi.stubEnv('VITE_FF_TEMAS_TIENDA', 'true')
    const html = pintar({ apariencia: fondo() })
    expect(html).toContain('hc-fondo-tienda')
    expect(html).toContain('data-fondo')
    expect(html).toContain('relative isolate')
    expect(html).toContain('/api/img?p=tiendas%2Ffondo.webp')
    expect(html.indexOf('hc-fondo-tienda')).toBeLessThan(html.indexOf('Café tostado medio'))
    expect(html).toContain('aria-hidden="true"')
  })

  it('modo mosaico repite la imagen', () => {
    vi.stubEnv('VITE_FF_TEMAS_TIENDA', 'true')
    const html = pintar({ apariencia: fondo('mosaico') })
    expect(html).toContain('data-modo="mosaico"')
    expect(html).toContain('<pattern')
  })

  it('con el interruptor apagado no se pinta el fondo aunque venga imagen', () => {
    vi.stubEnv('VITE_FF_TEMAS_TIENDA', '')
    const html = pintar({ apariencia: fondo() })
    expect(html).not.toContain('hc-fondo-tienda')
    expect(html).not.toContain('data-fondo')
  })

  it('un fondo en revisión no se pinta', () => {
    vi.stubEnv('VITE_FF_TEMAS_TIENDA', 'true')
    expect(pintar({ apariencia: { fondoUrl: '/api/public/imagenes/123e4567-e89b-12d3-a456-426614174000', fondoModo: 'cubrir' } })).not.toContain('hc-fondo-tienda')
  })

  it('con las fichas v2 el velo toma el color de la página del estilo', () => {
    vi.stubEnv('VITE_FF_TEMAS_TIENDA', 'true')
    const html = pintar({ apariencia: fondo(), v2: true })
    expect(html).toMatch(/--hc-velo-color:#[0-9a-f]{6}/i)
    expect(html).toContain('hc-estilo-tienda')
  })

  it('el acento de marca del negocio gana siempre al del estilo (también el predeterminado); sin acento, el del estilo', () => {
    expect(pintar({ v2: true, empresa: { ...BASE.empresa, colorAcento: '#2B6C8F' } })).toContain('--t-accent:#2B6C8F')
    expect(pintar({ v2: true, empresa: { ...BASE.empresa, colorAcento: '#1747A8' } })).toContain('--t-accent:#1747A8')
    expect(pintar({ v2: true, empresa: { ...BASE.empresa, colorAcento: undefined } })).not.toContain('--t-accent:#1747A8')
  })
})
