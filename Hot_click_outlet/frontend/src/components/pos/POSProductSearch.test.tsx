import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))

const estado = vi.hoisted(() => ({ puedeProductos: true }))
vi.mock('@/app/useRutaPanel', () => ({ default: () => '/pyme' }))
vi.mock('@/utils/capacidades', () => ({
  usePuede: (cap: string) => cap === 'productos' && estado.puedeProductos,
}))
vi.mock('./productSearch/usePOSProductSearch', () => ({
  usePOSProductSearch: () => ({
    categorias: [],
    catSel: null,
    productos: [],
    loadingCat: false,
    loadingProd: false,
    query: '',
    searchResults: [],
    searchLoading: false,
    avisoLectura: null,
    cerrarAvisoLectura: vi.fn(),
    inputRef: { current: null },
    cargarPorCategoria: vi.fn(),
    cargarTodos: vi.fn(),
    handleChange: vi.fn(),
    handleKeyDown: vi.fn(),
    handleAdd: vi.fn(),
  }),
}))

import POSProductSearch from './POSProductSearch'

function html(): string {
  return renderToStaticMarkup(
    createElement(MemoryRouter, null, createElement(POSProductSearch, { onAdd: vi.fn() })),
  )
}

describe('POSProductSearch sin productos', () => {
  beforeEach(() => {
    estado.puedeProductos = true
  })

  it('muestra el mensaje y la salida para crear el primer producto si puede gestionar productos', () => {
    const out = html()
    expect(out).toContain('Este negocio aún no tiene productos para vender en caja')
    expect(out).toContain('Agregar mi primer producto')
    expect(out).toContain('href="/pyme/productos/nuevo"')
    expect(out).toContain('min-h-11')
  })

  it('un cajero sin capacidad productos solo ve el mensaje informativo', () => {
    estado.puedeProductos = false
    const out = html()
    expect(out).toContain('Este negocio aún no tiene productos para vender en caja')
    expect(out).not.toContain('Agregar mi primer producto')
    expect(out).not.toContain('/productos/nuevo')
  })
})
