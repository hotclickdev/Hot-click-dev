import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { HelmetProvider } from 'react-helmet-async'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'

// La plantilla trae el encabezado (navegador, catálogo): acá solo importa el contenido de la página.
vi.mock('@/components/comprador/PaginaInformativa', () => {
  const contenido = ({ children }: { children: ReactNode }) => children
  return { default: contenido, BloqueInformativo: contenido }
})

import en from '@/i18n/locales/en.json'
import es from '@/i18n/locales/es.json'
import pt from '@/i18n/locales/pt.json'
import PoliticaDevolucionesPage from '@/pages/PoliticaDevolucionesPage'
import { returnPolicyJsonLd } from '@/pages/devoluciones/devolucionesData'

const pagina = es.politicaDevolucion.pagina

describe('política de devoluciones: el retracto sigue vigente después de la entrega', () => {
  it('lo aclara dentro de la tarjeta «Entregado», con enlace a /devoluciones', () => {
    const html = renderToStaticMarkup(createElement(HelmetProvider, null,
      createElement(MemoryRouter, null, createElement(PoliticaDevolucionesPage))))
    const tarjeta = html.split('<li').find((li) => li.includes(`>${pagina.momentos.entregado.titulo}</h3>`))?.split('</li>')[0] ?? ''
    expect(tarjeta).toContain(pagina.no)
    expect(tarjeta).toContain(pagina.retracto)
    expect(tarjeta).toMatch(new RegExp(`<a[^>]*href="/devoluciones"[^>]*>${pagina.irRetracto}</a>`))
    expect(html.split(pagina.retracto)).toHaveLength(2)
  })

  it('los tres idiomas dicen el mismo plazo que publica /devoluciones', () => {
    const dias = String(returnPolicyJsonLd.merchantReturnDays)
    expect(es.politicaDevolucion.pagina.retracto).toContain(`${dias} días hábiles`)
    expect(en.politicaDevolucion.pagina.retracto).toContain(`${dias} business days`)
    expect(pt.politicaDevolucion.pagina.retracto).toContain(`${dias} dias úteis`)
  })
})
