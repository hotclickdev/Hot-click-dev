import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import ContadorProductosPlan from './ContadorProductosPlan'

// zustand en SSR lee el estado inicial, así que se simula el store.
const tenant = vi.hoisted(() => ({
  planNombre: 'EMPRENDEDOR',
  loaded: true,
  loadError: false,
  usoCargado: true,
  usoProductos: 3,
  maxProductos: 5,
}))
vi.mock('@/store/tenantStore', () => ({
  default: Object.assign((sel: (s: typeof tenant) => unknown) => sel(tenant), { getState: () => tenant }),
}))

function render(parcial: Partial<typeof tenant>, hrefPlan?: string) {
  Object.assign(tenant, { planNombre: 'EMPRENDEDOR', loaded: true, loadError: false, usoCargado: true, usoProductos: 3, maxProductos: 5 }, parcial)
  return renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ContadorProductosPlan, { hrefPlan })))
}

describe('ContadorProductosPlan (P1-7)', () => {
  it('Emprendedor con 3 productos ve «3 de 5 productos»', () => {
    const html = render({})
    expect(html).toContain('3 de 5 productos')
    expect(html).toContain('data-estado="ok"')
    expect(html).toContain('role="progressbar"')
  })

  it('PyME con 15 de 15 ve el aviso de límite con enlace a su plan', () => {
    const html = render({ planNombre: 'PYME', usoProductos: 15, maxProductos: 15 }, '/pyme/plan')
    expect(html).toContain('15 de 15 productos')
    expect(html).toContain('Llegaste al límite')
    expect(html).toContain('href="/pyme/plan"')
  })

  it('Emprendedor con 7 (sobre el tope) conserva todo y no esconde el contador', () => {
    const html = render({ usoProductos: 7 })
    expect(html).toContain('7 de 5 productos')
    expect(html).toContain('Los conservás todos')
  })

  it('Negocio Plus ve el total y «sin límite», sin barra', () => {
    const html = render({ planNombre: 'NEGOCIO_PLUS', usoProductos: 40, maxProductos: -1 })
    expect(html).toContain('40 productos · sin límite en tu plan')
    expect(html).not.toContain('role="progressbar"')
  })

  it('no pinta nada mientras no llegó el uso (evita un «0 de 5» falso), si falló la carga o si no es un plan de vendedor', () => {
    expect(render({ usoCargado: false })).toBe('')
    expect(render({ loaded: false })).toBe('')
    expect(render({ loadError: true })).toBe('')
    expect(render({ planNombre: 'ADMIN' })).toBe('')
    expect(render({ planNombre: 'FREE' })).toBe('')
  })
})
