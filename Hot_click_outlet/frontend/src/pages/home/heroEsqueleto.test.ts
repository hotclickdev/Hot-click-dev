import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { describe, expect, it } from 'vitest'
import '@/i18n'

const { HeroInicio } = await import('@/pages/HomePage')

/** En SSR las consultas quedan pendientes: es el primer pintado del celular antes de que responda el API. */
function pintarHeroCargando() {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return renderToStaticMarkup(
    createElement(QueryClientProvider, { client: cliente },
      createElement(MemoryRouter, null, createElement(HeroInicio, { conPestanas: true }))),
  )
}

describe('Hero del inicio: reserva el alto de los destacados mientras cargan (CLS, F4-003)', () => {
  it('pinta 4 tarjetas vacías del tamaño de ProductCard (167x280), ocultas al lector', () => {
    const html = pintarHeroCargando()
    expect(html.match(/data-testid="destacado-esqueleto"/g) ?? []).toHaveLength(4)
    expect(html).toContain('aspect-[167/280]')
    expect(html).toMatch(/<li aria-hidden="true" data-testid="destacado-esqueleto" class="w-\[167px\] shrink-0/)
  })
})
