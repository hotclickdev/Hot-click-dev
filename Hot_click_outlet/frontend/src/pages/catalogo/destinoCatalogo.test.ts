import { describe, expect, it } from 'vitest'
import { destinoCatalogo, esConsultaDeCatalogo, slugDeEnlaceViejo } from './destinoCatalogo'

const CATEGORIAS = [{ id: 7, slug: 'ropa-y-moda' }, { id: 8, slug: 'hogar' }]
const p = (query: string) => new URLSearchParams(query)

describe('slugDeEnlaceViejo con la categoría renombrada', () => {
  const renombrada = [{ id: 9, slug: 'hogar-2', nombreOriginal: 'Casa y Jardín' }]
  it('la encuentra por su nombre aunque el slug sea otro', () => {
    expect(slugDeEnlaceViejo('Casa y Jardín', renombrada)).toBe('hogar-2')
    expect(slugDeEnlaceViejo('casa-y-jardin', renombrada)).toBe('hogar-2')
  })
  it('no la encuentra por un nombre ajeno', () => expect(slugDeEnlaceViejo('Ropa', renombrada)).toBeNull())
})

describe('esConsultaDeCatalogo', () => {
  it.each(['search=taza', 'q=taza', 'search=taza&cat=7', 'marcaId=3', 'marcas=3,4', 'ai=1', 'ai=1&q=regalo', 'sort=para_vos'])(
    '/productos?%s sigue mostrando resultados', (query) => expect(esConsultaDeCatalogo(p(query))).toBe(true),
  )
  it.each(['', 'search=', 'search=%20', 'cat=7', 'categoria=hogar', 'page=2', 'sort=price_asc', 'utm_source=ig'])(
    '/productos?%s redirige', (query) => expect(esConsultaDeCatalogo(p(query))).toBe(false),
  )
})

describe('destinoCatalogo', () => {
  it.each([
    ['', '/categorias'],
    ['page=2&sort=price_asc', '/categorias'],
    ['cat=7', '/categoria/ropa-y-moda'],
    ['categoria=7', '/categoria/ropa-y-moda'],
    ['categoria=ropa-y-moda', '/categoria/ropa-y-moda'],
    ['categoria=Ropa%20y%20Moda', '/categoria/ropa-y-moda'],
    ['cat=999', '/categorias'],
    ['cat=8&utm_source=ig&page=3', '/categoria/hogar?utm_source=ig'],
  ])('/productos?%s va a %s', (query, destino) => expect(destinoCatalogo(p(query), CATEGORIAS)).toBe(destino))
})
