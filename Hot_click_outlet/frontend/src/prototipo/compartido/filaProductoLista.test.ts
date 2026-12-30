import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import FilaProductoLista from './FilaProductoLista'
import NegocioPertenenciaChip from './NegocioPertenenciaChip'
import type { ProductoListaItem } from './productosListaHelpers'

// zustand en SSR lee el estado inicial, así que se simulan los stores.
const auth = vi.hoisted(() => ({
  empresaId: 'e1' as string | null,
  empresaNombre: 'Panadería La Espiga' as string | null,
  empresaSlug: 'la-espiga' as string | null,
}))
const tenant = vi.hoisted(() => ({ planNombre: 'PYME' as string | null, loadTenantInfo: () => {} }))
vi.mock('@/store/authStore', () => ({ default: (sel: (s: typeof auth) => unknown) => sel(auth) }))
vi.mock('@/store/tenantStore', () => ({ default: (sel: (s: typeof tenant) => unknown) => sel(tenant) }))

const conRouter = (nodo: ReactNode) =>
  renderToStaticMarkup(createElement(StaticRouter, { location: '/productos' }, nodo))

function producto(parcial: Partial<ProductoListaItem>): ProductoListaItem {
  return {
    id: '1',
    nombre: 'Café de altura',
    categoria: 'Tecnología',
    precio: 8500,
    estado: 'Publicado',
    reciente: false,
    ...parcial,
  }
}

describe('FilaProductoLista', () => {
  const ORIGINAL = 'https://outlet.s3.us-east-1.amazonaws.com/productos/abc.jpg'

  it('la foto va por ImagenLiviana: miniatura o proxy, nunca la original como primera opción', () => {
    const html = conRouter(createElement(FilaProductoLista, { producto: producto({ imagenUrl: ORIGINAL }), to: '/p/1' }))
    expect(html).toContain('sizes="56px"')
    expect(html).toContain('80w')
    expect(html).toContain('/api/img')
    expect(html).not.toContain(`src="${ORIGINAL}"`)
  })

  it('conserva width/height 56 y alt vacío para que la fila no salte al cargar', () => {
    const html = conRouter(createElement(FilaProductoLista, { producto: producto({ imagenUrl: ORIGINAL }), to: '/p/1' }))
    expect(html).toContain('width="56"')
    expect(html).toContain('height="56"')
    expect(html).toContain('alt=""')
  })

  it('sin foto muestra la Miniatura', () => {
    const html = conRouter(createElement(FilaProductoLista, { producto: producto({}), to: '/p/1' }))
    expect(html).not.toContain('<img')
  })

  it('las etiquetas de categoría y estado ya no usan 9 px', () => {
    const html = conRouter(createElement(FilaProductoLista, {
      producto: producto({ categoria: 'Jardinería y Plantas', estado: 'Pausado' }),
      to: '/p/1',
    }))
    expect(html).not.toContain('text-[9px]')
    expect(html).toContain('text-[12px]')
  })
})

describe('NegocioPertenenciaChip', () => {
  it('sin texto menor a 12 px y el nombre sigue recortándose', () => {
    for (const variante of ['compact', 'card'] as const) {
      const html = renderToStaticMarkup(createElement(NegocioPertenenciaChip, { variante }))
      expect(html).not.toContain('text-[10px]')
      expect(html).not.toContain('text-[11px]')
      expect(html).toContain('text-[12px]')
      expect(html).toContain('truncate')
    }
  })

  it('sin negocio autenticado no pinta nada', () => {
    auth.empresaNombre = null
    expect(renderToStaticMarkup(createElement(NegocioPertenenciaChip, {}))).toBe('')
    auth.empresaNombre = 'Panadería La Espiga'
  })
})
