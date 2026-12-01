import { describe, it, expect } from 'vitest'
import {
  parsePageFromSearchParams,
  parseSearchFromSearchParams,
  catalogoSearchParamsFromState,
  debeReiniciarPagina,
  soloCambiaPagina,
  paginaEnRango,
  claveMarcas,
  type FiltrosPaginados,
} from './catalogoFiltros'

const sp = (q: string) => new URLSearchParams(q)

describe('M3: la página vive en la URL (?page= 1-based)', () => {
  it('/productos?page=2 abre la segunda página (índice 1)', () => {
    expect(parsePageFromSearchParams(sp('page=2'))).toBe(1)
  })

  it('sin page, page=1, page=0, negativa o basura → primera página', () => {
    for (const q of ['', 'page=1', 'page=0', 'page=-3', 'page=abc']) {
      expect(parsePageFromSearchParams(sp(q))).toBe(0)
    }
  })

  it('el estado escribe la página 1-based y omite la primera', () => {
    const base = { search: '', category: '', marcasFilter: new Set<string>(), sort: 'default' }
    expect(catalogoSearchParamsFromState({ ...base, page: 0 })).toEqual({})
    expect(catalogoSearchParamsFromState({ ...base, page: 1 })).toEqual({ page: '2' })
  })

  it('ida y vuelta: URL → estado → URL conserva la página', () => {
    const page = parsePageFromSearchParams(sp('page=5'))
    const params = catalogoSearchParamsFromState({ search: '', category: '', marcasFilter: new Set(), page, sort: 'default' })
    expect(params.page).toBe('5')
  })

  it('una página fuera de rango se recorta a la última', () => {
    expect(paginaEnRango(98, 3)).toBe(2)
    expect(paginaEnRango(1, 3)).toBe(1)
    expect(paginaEnRango(-1, 3)).toBe(0)
    expect(paginaEnRango(4, 0)).toBe(0)
  })
})

describe('M3: q es alias de search', () => {
  it('/productos?q=cafe busca "cafe"', () => {
    expect(parseSearchFromSearchParams(sp('q=cafe'))).toBe('cafe')
  })

  it('search manda sobre q', () => {
    expect(parseSearchFromSearchParams(sp('search=te&q=cafe'))).toBe('te')
  })

  it('con ?ai=1, q es la pregunta del chat y no filtra el catálogo', () => {
    expect(parseSearchFromSearchParams(sp('ai=1&q=regalo para mamá'))).toBe('')
  })

  it('la URL que se escribe usa search (canónico), no q', () => {
    const search = parseSearchFromSearchParams(sp('q=cafe'))
    const params = catalogoSearchParamsFromState({ search, category: '', marcasFilter: new Set(), page: 0, sort: 'default' })
    expect(params).toEqual({ search: 'cafe' })
  })
})

describe('debeReiniciarPagina', () => {
  const f = (over: Partial<FiltrosPaginados> = {}): FiltrosPaginados => ({
    search: '', category: '', marcas: '', resto: 'default|ok||||', ...over,
  })
  const urlDe = (x: FiltrosPaginados) => ({ search: x.search, category: x.category, marcas: x.marcas })

  it('el usuario escribe una búsqueda (la URL todavía no la tiene) → página 1', () => {
    expect(debeReiniciarPagina(f(), f({ search: 'cafe' }), urlDe(f()))).toBe(true)
  })

  it('el usuario cambia un filtro que no vive en la URL (precio, stock, orden) → página 1', () => {
    expect(debeReiniciarPagina(f(), f({ resto: 'price_asc|ok||||' }), urlDe(f()))).toBe(true)
  })

  it('la búsqueda llegó desde la URL (enlace o atrás) → respeta la page de esa URL', () => {
    const next = f({ search: 'cafe', category: '7' })
    expect(debeReiniciarPagina(f(), next, urlDe(next))).toBe(false)
  })

  it('sin cambios → no reinicia', () => {
    expect(debeReiniciarPagina(f(), f(), urlDe(f()))).toBe(false)
  })
})

describe('soloCambiaPagina (historial)', () => {
  it('"Siguiente" (solo cambia page) → nueva entrada en el historial', () => {
    expect(soloCambiaPagina(sp('search=cafe'), sp('search=cafe&page=2'))).toBe(true)
    expect(soloCambiaPagina(sp('page=2&cat=3'), sp('cat=3&page=3'))).toBe(true)
  })

  it('cambio de filtro o de nada → reemplaza', () => {
    expect(soloCambiaPagina(sp('search=cafe'), sp('search=te'))).toBe(false)
    expect(soloCambiaPagina(sp('search=cafe&page=2'), sp('search=te'))).toBe(false)
    expect(soloCambiaPagina(sp('page=2'), sp('page=2'))).toBe(false)
  })
})

describe('claveMarcas', () => {
  it('no depende del orden', () => {
    expect(claveMarcas(new Set(['3', '1']))).toBe(claveMarcas(new Set(['1', '3'])))
  })
})
