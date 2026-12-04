// @vitest-environment jsdom
import { describe, it, expect, vi } from 'vitest'
import { createElement as h, act } from 'react'
import { createRoot } from 'react-dom/client'
import { MemoryRouter, Link, useSearchParams, useLocation } from 'react-router-dom'
import { useCatalogoFiltros } from './useCatalogoFiltros'

vi.mock('@/hooks/useGustosPerfil', () => ({ useGustosPerfil: () => ({ perfil: null, loading: false }) }))
;(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true

function Harness() {
  const [sp, setSp] = useSearchParams()
  const f = useCatalogoFiltros(sp, setSp)
  const loc = useLocation()
  return h('div', null,
    h(Link, { to: '/productos?cat=107', id: 'rep' }, 'reposteria'),
    h(Link, { to: '/productos?cat=109', id: 'com' }, 'comidas'),
    h('span', { id: 'estado' }, f.category),
    h('span', { id: 'url' }, loc.search),
  )
}

describe('useCatalogoFiltros: cambio de categoría por enlace (header)', () => {
  it('la URL y el estado terminan en la categoría nueva; no se reescribe la anterior', async () => {
    const el = document.createElement('div')
    document.body.appendChild(el)
    const root = createRoot(el)
    await act(async () => {
      root.render(h(MemoryRouter, { initialEntries: ['/productos?cat=109'] }, h(Harness)))
    })
    const leer = (id: string) => el.querySelector('#' + id)!.textContent
    const clic = async (id: string) => {
      await act(async () => { (el.querySelector('#' + id) as HTMLElement).click() })
      await act(async () => { await new Promise((r) => setTimeout(r, 20)) })
    }
    await clic('rep')
    expect(leer('url')).toBe('?cat=107')
    expect(leer('estado')).toBe('107')
    await clic('com')
    expect(leer('url')).toBe('?cat=109')
    expect(leer('estado')).toBe('109')
    await act(async () => root.unmount())
  })
})
