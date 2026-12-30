import { beforeAll, describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { readFileSync } from 'node:fs'
import i18n from '@/i18n'
import AlertaSinCategorias from '@/pages/admin/productos/AlertaSinCategorias'
import RutaNoEncontradaPage from './RutaNoEncontradaPage'

const leer = (ruta: string) => readFileSync(new URL(ruta, import.meta.url), 'utf8')

describe('rutas desconocidas del panel (F2-25)', () => {
  beforeAll(async () => { await i18n.changeLanguage('es') })

  it('muestra un título y dos salidas dentro del mismo panel', () => {
    const html = renderToStaticMarkup(
      createElement(MemoryRouter, null,
        createElement(RutaNoEncontradaPage, { inicio: '/pyme', ayuda: '/pyme/ayuda' })),
    )
    expect(html).toContain('No encontramos esta pantalla')
    expect(html).toMatch(/href="\/pyme"[^>]*>Ir al inicio del panel</)
    expect(html).toMatch(/href="\/pyme\/ayuda"[^>]*>Ver ayuda</)
  })

  it('los dos árboles de rutas del vendedor tienen comodín', () => {
    for (const archivo of ['./SellerRoutes.tsx', '../emprendedor/EmprendedorRoutes.tsx']) {
      expect(leer(archivo), archivo).toMatch(/path="\*"[\s\S]{0,40}element=\{<LazyPage><RutaNoEncontradaPage/)
    }
  })
})

describe('alerta de producto sin categorías', () => {
  it('no enlaza a la pantalla retirada /admin/categorias y ofrece contacto', () => {
    const html = renderToStaticMarkup(
      createElement(MemoryRouter, null, createElement(AlertaSinCategorias, { onCerrar: () => {} })),
    )
    expect(html).not.toContain('/admin/categorias')
    expect(html).toContain('href="/contacto"')
    expect(html).toContain('Contactar a HotClick')
  })
})
