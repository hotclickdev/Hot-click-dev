import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import { describe, expect, it } from 'vitest'
import { ToastProvider } from '@/components/ui/Toast'
import i18n from '@/i18n'
import { APARIENCIA_VACIA, type AparienciaTienda } from '@/services/aparienciaTienda'
import type { Producto } from '@/types/producto'
import VistaPreviaTienda from './VistaPreviaTienda'

const PRODUCTOS = [
  { id: 1, nombre: 'Café tostado medio', precio: 5200, precioVenta: 5200, stock: 5 },
  { id: 2, nombre: 'Galletas de avena', precio: 2400, precioVenta: 2400, stock: 5 },
] as Producto[]
const EMPRESA = { nombreComercial: 'Café La Loma', tagline: 'Del cafetal a tu taza', categoriaNegocio: 'Cafetería', zonaEnvio: 'todo el país' }

function pintar(apariencia: AparienciaTienda): string {
  return renderToStaticMarkup(
    createElement(I18nextProvider, { i18n }, createElement(ToastProvider, null, createElement(MemoryRouter, null,
      createElement(VistaPreviaTienda, { apariencia, empresa: EMPRESA, nombre: 'Café La Loma', productos: PRODUCTOS })))),
  )
}

describe('VistaPreviaTienda', () => {
  it('sin tema explica que la tienda se ve como siempre y no dibuja el perfil', () => {
    const html = pintar(APARIENCIA_VACIA)
    expect(html).toContain('Vista previa de tu tienda')
    expect(html).toContain('Sin tema tu tienda se ve como hasta ahora')
    expect(html).not.toContain('data-tema-tienda')
  })

  it('con un tema dibuja el perfil real (nombre, frase, productos y tema) con el borrador', () => {
    const html = pintar({ temaId: 'panaderia', fondoUrl: null, fondoModo: 'cubrir' })
    expect(html).toContain('data-tema-tienda="panaderia"')
    for (const texto of ['Café La Loma', 'Del cafetal a tu taza', 'Café tostado medio', 'Galletas de avena']) expect(html).toContain(texto)
    expect(html).toContain('/tienda/vista-previa/producto/1')
    expect(html).toContain('width:390px')
  })

  it('cambiar el tema del borrador cambia el tema dibujado', () => {
    expect(pintar({ temaId: 'cancha', fondoUrl: null, fondoModo: 'cubrir' })).toContain('data-tema-tienda="cancha"')
    expect(pintar({ temaId: 'calma', fondoUrl: null, fondoModo: 'cubrir' })).toContain('data-tema-tienda="calma"')
  })

  it('el borrador con imagen de fondo pinta el fondo en el modo elegido', () => {
    const url = 'https://hotclick-media.s3.us-east-2.amazonaws.com/tiendas/fondo.webp'
    expect(pintar({ temaId: 'calma', fondoUrl: url, fondoModo: 'cubrir' })).toMatch(/data-modo="cubrir"/)
    const mosaico = pintar({ temaId: 'calma', fondoUrl: url, fondoModo: 'mosaico' })
    expect(mosaico).toMatch(/data-modo="mosaico"/)
    expect(mosaico).toContain('<pattern')
  })

  it('la vista es solo para mirar (inerte), tiene región con nombre y alternadores accesibles', () => {
    const html = pintar({ temaId: 'calma', fondoUrl: null, fondoModo: 'cubrir' })
    expect(html).toMatch(/role="region"[^>]*aria-label="Vista previa de tu tienda en Celular"|aria-label="Vista previa de tu tienda en Celular"[^>]*role="region"/)
    expect(html).toContain('inert')
    expect(html).toContain('aria-pressed="true"')
    for (const texto of ['Celular', 'Computador', 'Claro', 'Oscuro']) expect(html).toContain(texto)
    expect(html).toContain('data-vista-tt="claro"')
  })

  it('una imagen en revisión avisa que todavía no se ve', () => {
    const html = pintar({ temaId: 'calma', fondoUrl: '/api/public/imagenes/123e4567-e89b-12d3-a456-426614174000', fondoModo: 'cubrir' })
    expect(html).toContain('está en revisión')
  })
})
