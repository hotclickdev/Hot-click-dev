import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import '@/i18n'
import type { Producto } from '@/types/producto'
import { ToastProvider } from '@/components/ui/Toast'
import ParentCategoryRow from './ParentCategoryRow'
import MasDeLaMarca from '../producto/MasDeLaMarca'
import type { CatalogChildItem } from './catalogoTipos'

// Se pintan los componentes reales (SSR) y se aserta sobre el HTML de cada elemento,
// no sobre el texto del archivo fuente.
const base = {
  id: 1, nombre: 'Zapatos running rojo', precio: 6200, stock: 10, empresaNombre: 'Bruma Café', imagenUrl: 'foto.jpg',
}

const hijo = (childId: number, childName: string): CatalogChildItem => ({
  childId, childName, count: 1, product: { ...base, id: childId, nombre: childName } as unknown as Producto,
})

const pintarFila = () =>
  renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ToastProvider, null,
    createElement(ParentCategoryRow, {
      catName: 'Belleza', catId: 7, totalCount: 9, onVerMas: () => {},
      childItems: [hijo(11, 'Labiales'), hijo(12, 'Cremas'), hijo(13, 'Shampoos')],
    }))))

const pintarMarca = () =>
  renderToStaticMarkup(createElement(MemoryRouter, null, createElement(ToastProvider, null,
    createElement(MasDeLaMarca, {
      fuente: { tipo: 'marca', clave: 'marca:1', marcaId: 1, nombre: 'Bruma', verTodos: '/productos?marcaId=1' },
      productos: [{ ...base } as unknown as Producto], total: 6,
    }))))

/** Primer tag de apertura que calza: para asertar la clase del elemento exacto y no de toda la fila. */
const apertura = (html: string, expr: RegExp) => html.match(expr)?.[0] ?? ''

describe('ParentCategoryRow: legible en celular', () => {
  const html = pintarFila()
  const h2 = apertura(html, /<h2 [^>]*>/)
  const verMas = apertura(html, /<button [^>]*aria-labelledby="[^"]*"[^>]*>/)

  it('el título se recorta si el nombre es largo: min-w-0 y truncate en el h2', () => {
    expect(h2).toContain('min-w-0')
    expect(h2).toContain('truncate')
  })

  it('el contador no se recorta y los nombres de hijos quedan en 12 px (sin 11 px)', () => {
    const chip = apertura(html, /<span class="[^"]*text-\[12px\] font-semibold leading-\[14px\][^"]*"/)
    expect(chip).toContain('shrink-0')
    expect(chip).toContain('text-[12px]')
    expect(chip).not.toContain('text-[11px]')
    expect(html).toContain('truncate px-0.5 text-[12px]')
  })

  it('«Ver más» llega a 44 px de alto con inline-flex y no encoge', () => {
    expect(verMas).toContain('inline-flex min-h-11 shrink-0 items-center')
  })

  it('une «Ver más» al nombre de su categoría con aria-labelledby', () => {
    const idTitulo = h2.match(/id="([^"]+)"/)?.[1] ?? ''
    const [idBoton, etiquetadoPor] = verMas.match(/id="([^"]+)" aria-labelledby="([^"]+)"/)?.slice(1) ?? []
    expect(html).toContain('>Belleza</h2>')
    expect(etiquetadoPor).toBe(`${idBoton} ${idTitulo}`)
  })
})

describe('MasDeLaMarca: legible en celular', () => {
  const html = pintarMarca()
  const iniciales = apertura(html, /<span aria-hidden="true" class="[^"]*text-\[10px\][^"]*"/)
  const h2 = apertura(html, /<h2 [^>]*>/)
  const verTodos = html.match(/<a [^>]*min-h-11[^>]*>[\s\S]*?<\/a>/)?.[0] ?? ''

  it('las iniciales decorativas quedan en 10 px, ocultas al lector', () => {
    expect(iniciales).toContain('text-[10px]')
    expect(iniciales).toContain('aria-hidden="true"')
  })

  it('el encabezado no deja textos de 11 px', () => {
    expect(iniciales).not.toContain('text-[11px]')
    expect(h2).not.toContain('text-[11px]')
    expect(verTodos).not.toContain('text-[11px]')
  })

  it('«Ver todos» llega a 44 px de alto en el enlace del encabezado', () => {
    expect(verTodos).toContain('min-h-11')
    expect(verTodos).toContain('shrink-0')
    expect(verTodos).toContain('>Ver todos<')
  })
})
