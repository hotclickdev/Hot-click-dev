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
import { TEMAS_TIENDA } from './tiendaTheme'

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

  it('con colores propios y el interruptor encendido el acento del negocio gana al del estilo; sin acento propio, el del estilo', () => {
    expect(pintar({ v2: true, coloresMarca: true, empresa: { ...BASE.empresa, colorAcento: '#2B6C8F' } })).toContain('--t-accent:#2B6C8F')
    expect(pintar({ v2: true, coloresMarca: true, empresa: { ...BASE.empresa, colorPrimario: '#7A2E3A', colorAcento: '#1747A8' } })).not.toContain('--t-accent:#1747A8')
    expect(pintar({ v2: true, coloresMarca: true, empresa: { ...BASE.empresa, colorAcento: undefined } })).not.toContain('--t-accent:#1747A8')
  })
})

describe('regresión: una tienda sin colores propios se ve exactamente como en master', () => {
  const CLASES_MASTER = [
    'background-color:var(--t-secondary)', // banner
    'bg-[var(--t-surface)] lg:border-b lg:border-[var(--t-border)]', // encabezado
  ]
  const CATEGORIAS = [{ id: 1, nombreCategoria: 'Granos' }] as TiendaHomeVistaProps['categorias']
  const sinColor = { nombreComercial: 'Café La Loma', categoriaNegocio: 'Cafetería' }
  const porDefecto = { ...sinColor, colorPrimario: '#E73B33', colorSecundario: '#152B5E', colorAcento: '#1747A8' }
  const personalizados = { ...sinColor, colorPrimario: '#2F6B4F', colorSecundario: '#1D3B2C', colorAcento: '#3F7D5E' }

  it('sin personalizar (nulos o los predeterminados), con el interruptor encendido o apagado, la salida es la de master', () => {
    for (const estilo of ['panaderia', 'cafe', 'casero', 'moda', 'casa', 'mano', 'tecnologia', 'natural', '']) {
      for (const v2 of [true, false]) {
        const base = { v2, categorias: CATEGORIAS, empresa: { ...sinColor, estiloTienda: estilo } }
        const referencia = pintar({ ...base, coloresMarca: false })
        for (const coloresMarca of [true, false]) {
          for (const colores of [{}, { colorPrimario: null, colorSecundario: null, colorAcento: null } as unknown as Partial<NonNullable<TiendaHomeVistaProps['empresa']>>, porDefecto, { colorAcento: '#1747a8' }]) {
            expect(pintar({ ...base, coloresMarca, empresa: { ...base.empresa, ...colores } }), `${estilo} v2=${v2} marca=${coloresMarca}`).toBe(referencia)
          }
        }
        for (const clase of CLASES_MASTER) expect(referencia).toContain(clase)
        expect(referencia).toContain('border-[var(--t-border)] bg-[var(--t-surface)] text-hc-n-900')
        expect(referencia).not.toContain('color-mix')
        expect(referencia).not.toContain('background-color:var(--t-primary)')
        if (v2) expect(referencia).toContain(`--t-accent:${TEMAS_TIENDA[estilo ? (estilo as keyof typeof TEMAS_TIENDA) : 'cafe'].acento}`)
      }
    }
  })

  it('con el interruptor apagado, aunque haya colores guardados, es la salida de master', () => {
    for (const v2 of [true, false]) {
      const base = { v2, categorias: CATEGORIAS }
      expect(pintar({ ...base, coloresMarca: false, empresa: personalizados })).toBe(pintar({ ...base, coloresMarca: false, empresa: sinColor }))
      expect(pintar({ ...base, empresa: personalizados })).toBe(pintar({ ...base, empresa: sinColor }))
    }
  })

  it('personalizados y con el interruptor encendido: banner principal, fondos suaves, acento propio', () => {
    const html = pintar({ v2: true, coloresMarca: true, categorias: CATEGORIAS, empresa: personalizados })
    expect(html).toContain('background-color:var(--t-primary)')
    expect(html).toContain('color-mix(in_srgb,var(--t-secondary)_7%')
    expect(html).toContain('border-[color-mix(in_srgb,var(--t-secondary)_35%')
    expect(html).toContain('--t-accent:#3F7D5E')
  })

  it('personalizó solo el acento: el banner sigue siendo el secundario de siempre', () => {
    const html = pintar({ v2: true, coloresMarca: true, empresa: { ...sinColor, colorAcento: '#3F7D5E' } })
    expect(html).toContain('background-color:var(--t-secondary)')
    expect(html).toContain('--t-accent:#3F7D5E')
    expect(html).not.toContain('color-mix')
  })

  it('el patrón (estilo) no cambia los colores personalizados', () => {
    const accento = (estilo: string) => /--t-accent:(#[0-9A-Fa-f]{6})/.exec(pintar({ v2: true, coloresMarca: true, empresa: { ...personalizados, estiloTienda: estilo } }))?.[1]
    for (const estilo of ['panaderia', 'cafe', 'casero', 'moda', 'casa', 'mano', 'tecnologia', 'natural']) expect(accento(estilo)).toBe('#3F7D5E')
  })
})
