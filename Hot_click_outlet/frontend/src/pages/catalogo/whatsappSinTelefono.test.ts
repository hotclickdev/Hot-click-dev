import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

// Build sin VITE_SOPORTE_TELEFONO: ningún enlace debe quedar como wa.me/ sin número (QA C-007).
vi.mock('@/config/soporteTelefono', async (original) => ({
  ...(await original<typeof import('@/config/soporteTelefono')>()),
  SOPORTE_WA: '',
  SOPORTE_TELEFONO: '',
}))

const { default: SinResultados } = await import('./SinResultados')
const { default: CheckoutPayError } = await import('@/pages/checkout/CheckoutPayError')
const { enlaceSoporte } = await import('@/config/soporteTelefono')

function html(elemento: ReturnType<typeof createElement>): string {
  const cliente = new QueryClient()
  return renderToStaticMarkup(createElement(QueryClientProvider, { client: cliente }, createElement(MemoryRouter, null, elemento)))
}

describe('WhatsApp de soporte sin teléfono configurado', () => {
  it('enlaceSoporte cae en /contacto sin abrir otra pestaña; con número abre wa.me', () => {
    expect(enlaceSoporte('')).toEqual({ href: '/contacto' })
    expect(enlaceSoporte('00000000000', 'Hola & chao')).toEqual({
      href: 'https://wa.me/00000000000?text=Hola%20%26%20chao',
      target: '_blank',
      rel: 'noopener noreferrer',
    })
  })

  it('búsqueda sin resultados no pinta el botón de WhatsApp', () => {
    expect(html(createElement(SinResultados, { consulta: 'taza', sugeridos: [] }))).not.toContain('wa.me')
  })

  it('error de pago no ofrece el atajo de WhatsApp', () => {
    const salida = html(createElement(CheckoutPayError, {
      estado: 'failed', error: 'Tarjeta rechazada', intentos: 1, maxIntentos: 3,
      onPagar: () => undefined, toWhatsAppMessage: () => 'hola', errorBannerRef: { current: null },
    }))
    expect(salida).toContain('Tarjeta rechazada')
    expect(salida).not.toContain('wa.me')
  })
})
