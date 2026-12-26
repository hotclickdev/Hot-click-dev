import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ToastProvider } from '@/components/ui/Toast'
import i18n from '@/i18n'
import { APARIENCIA_VACIA, type AparienciaTienda } from '@/services/aparienciaTienda'
import type { Producto } from '@/types/producto'
import type { EmpresaTiendaPublica } from '@/types/tienda'
import VistaPreviaTienda, { ContenidoVistaPrevia } from './VistaPreviaTienda'

const PRODUCTOS = [
  { id: 1, nombre: 'Café tostado medio', precio: 5200, precioVenta: 5200, stock: 5 },
  { id: 2, nombre: 'Galletas de avena', precio: 2400, precioVenta: 2400, stock: 5 },
] as Producto[]
const EMPRESA: EmpresaTiendaPublica = { nombreComercial: 'Café La Loma', tagline: 'Del cafetal a tu taza', categoriaNegocio: 'Cafetería', zonaEnvio: 'todo el país' }
const PROPIA = 'https://hotclick-media.s3.us-east-2.amazonaws.com/tiendas/fondo.webp'

function pintarCon(componente: typeof VistaPreviaTienda, apariencia: AparienciaTienda, empresa: EmpresaTiendaPublica): string {
  return renderToStaticMarkup(
    createElement(I18nextProvider, { i18n }, createElement(ToastProvider, null, createElement(MemoryRouter, null,
      createElement(componente, { apariencia, empresa, productos: PRODUCTOS })))),
  )
}
/** La tienda dibujada dentro del marco. */
const pintar = (apariencia: AparienciaTienda, empresa: EmpresaTiendaPublica = EMPRESA) => pintarCon(ContenidoVistaPrevia, apariencia, empresa)
/** El marco: títulos, alternadores y el iframe (su contenido se dibuja en el navegador, con un portal). */
const pintarMarco = (apariencia: AparienciaTienda) => pintarCon(VistaPreviaTienda, apariencia, EMPRESA)

beforeEach(() => vi.stubEnv('VITE_FF_TEMAS_TIENDA', 'true'))
afterEach(() => vi.unstubAllEnvs())

describe('VistaPreviaTienda', () => {
  it('dibuja la tienda real (nombre, frase, productos y «Cómo comprarle») con el borrador, a ancho de celular', () => {
    const html = pintar(APARIENCIA_VACIA)
    for (const texto of ['Café La Loma', 'Café tostado medio', 'Galletas de avena', 'Cómo comprarle']) expect(html).toContain(texto)
    expect(html).toContain('/tienda/vista-previa/producto/1')
    expect(html).not.toContain('data-tema-tienda')
  })

  it('los colores del borrador llegan a la tienda como variables de marca', () => {
    const html = pintar(APARIENCIA_VACIA, { ...EMPRESA, colorPrimario: '#2F6B4F', colorSecundario: '#1D3B2C', colorAcento: '#3F7D5E' })
    expect(html).toContain('--t-primary:#2F6B4F')
    expect(html).toContain('--t-secondary:#1D3B2C')
    expect(html).toContain('--t-accent:#3F7D5E')
    expect(pintar(APARIENCIA_VACIA, { ...EMPRESA, colorPrimario: '#7A2E3A' })).toContain('--t-primary:#7A2E3A')
  })

  const COLORES = { colorPrimario: '#7A2E3A', colorSecundario: '#1D3B2C', colorAcento: '#3F7D5E' }
  const variable = (html: string, nombre: string) => new RegExp(`${nombre}:(#[0-9A-Fa-f]{6})`).exec(html)?.[1]

  it('cambiar el color principal cambia la vista previa: banner y variable de marca', () => {
    const roja = pintar(APARIENCIA_VACIA, { ...EMPRESA, ...COLORES })
    const verde = pintar(APARIENCIA_VACIA, { ...EMPRESA, ...COLORES, colorPrimario: '#2F6B4F' })
    expect(variable(roja, '--t-primary')).toBe('#7A2E3A')
    expect(variable(verde, '--t-primary')).toBe('#2F6B4F')
    expect(roja).not.toBe(verde)
    expect(verde).toContain('background-color:var(--t-primary)')
  })

  it('cambiar el patrón no altera los tres colores resueltos de la tienda', () => {
    const base = pintar(APARIENCIA_VACIA, { ...EMPRESA, ...COLORES, estiloTienda: 'mano' })
    for (const estilo of ['panaderia', 'cafe', 'casero', 'moda', 'casa', 'tecnologia', 'natural', '']) {
      const html = pintar(APARIENCIA_VACIA, { ...EMPRESA, ...COLORES, estiloTienda: estilo })
      for (const v of ['--t-primary', '--t-secondary', '--t-accent']) expect(variable(html, v), `${estilo} ${v}`).toBe(variable(base, v))
    }
    expect(variable(base, '--t-accent')).toBe('#3F7D5E')
  })

  it('los colores propios llegan a TiendaHomeVista; un acento sin personalizar deja el del estilo', () => {
    const html = pintar(APARIENCIA_VACIA, { ...EMPRESA, ...COLORES, colorAcento: '#1747A8', estiloTienda: 'cafe' })
    // El de más adentro (el del estilo) es el que se ve; el primero es el de marca de la envoltura.
    expect(Array.from(html.matchAll(/--t-accent:(#[0-9A-Fa-f]{6})/g)).pop()?.[1]).not.toBe('#1747A8')
    expect(variable(html, '--t-primary')).toBe('#7A2E3A')
    expect(variable(html, '--t-secondary')).toBe('#1D3B2C')
  })

  it('el marco de la vista previa es un iframe con sandbox allow-same-origin', () => {
    expect(pintarMarco(APARIENCIA_VACIA)).toContain('sandbox="allow-same-origin"')
  })

  it('el nombre y el logo del borrador se ven en la tienda', () => {
    const html = pintar(APARIENCIA_VACIA, { ...EMPRESA, nombreComercial: 'Taller Nuevo', logoUrl: 'blob:http://127.0.0.1/logo-nuevo' })
    expect(html).toContain('Taller Nuevo')
    expect(html).toContain('blob:http://127.0.0.1/logo-nuevo')
    expect(html).not.toContain('Café La Loma')
  })

  it('el borrador con imagen de fondo pinta el fondo en el modo elegido', () => {
    expect(pintar({ fondoUrl: PROPIA, fondoModo: 'cubrir' })).toMatch(/data-modo="cubrir"/)
    const mosaico = pintar({ fondoUrl: PROPIA, fondoModo: 'mosaico' })
    expect(mosaico).toMatch(/data-modo="mosaico"/)
    expect(mosaico).toContain('<pattern')
  })

  it('sin fondo no hay capa de fondo', () => {
    expect(pintar(APARIENCIA_VACIA)).not.toContain('hc-fondo-tienda')
  })

  it('el marco es un iframe con nombre, a ancho de celular, con alternadores accesibles', () => {
    const html = pintarMarco(APARIENCIA_VACIA)
    expect(html).toContain('Vista previa de tu tienda')
    expect(html).toMatch(/<iframe[^>]*title="Vista previa de tu tienda en Celular"/)
    expect(html).toContain('width:390px')
    expect(html).toContain('aria-pressed="true"')
    for (const texto of ['Celular', 'Computador', 'Claro', 'Oscuro']) expect(html).toContain(texto)
    expect(html).toContain('data-vista-modo="claro"')
  })

  it('una imagen en revisión avisa que todavía no se ve y no se pinta', () => {
    const imagen: AparienciaTienda = { fondoUrl: '/api/public/imagenes/123e4567-e89b-12d3-a456-426614174000', fondoModo: 'cubrir' }
    expect(pintarMarco(imagen)).toContain('está en revisión')
    expect(pintar(imagen)).not.toContain('hc-fondo-tienda')
  })
})
