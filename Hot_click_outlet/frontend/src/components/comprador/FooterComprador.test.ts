import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'
import FooterComprador from './FooterComprador'
import { CLAVE_ARTICULOS_BLOG_PUBLICADOS } from './useArticulosBlogPublicados'

async function pie(articulos: number | undefined): Promise<string> {
  await i18n.changeLanguage('es')
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  if (articulos !== undefined) cliente.setQueryData(CLAVE_ARTICULOS_BLOG_PUBLICADOS, articulos)
  return renderToStaticMarkup(
    createElement(QueryClientProvider, { client: cliente },
      createElement(I18nextProvider, { i18n },
        createElement(MemoryRouter, null, createElement(FooterComprador)))),
  )
}

describe('FooterComprador: enlace al blog', () => {
  it('blog vacío: sin enlace a /blog', async () => {
    const html = await pie(0)
    expect(html).not.toContain('href="/blog"')
    expect(html).toContain('href="/contacto"')
  })

  it('mientras no se sabe cuántos artículos hay: sin enlace a /blog', async () => {
    expect(await pie(undefined)).not.toContain('href="/blog"')
  })

  it('con un artículo publicado: el enlace vuelve', async () => {
    const html = await pie(1)
    expect(html).toContain('href="/blog"')
    expect(html).toContain('>Blog</a>')
  })
})
