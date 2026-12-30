import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import { describe, expect, it, vi } from 'vitest'
import i18n from '@/i18n'
import { ANCHOS_PROXY } from '@/utils/imageUtils'
import { ProductGrid, POS_GRILLA_PASO, TarjetaPos, visiblesGrilla, visiblesTrasVerMas } from './ProductGrid'
import { usePOSProductSearch } from './usePOSProductSearch'
import type { ProductoPos } from './posProductSearchHelpers'

const p = (id: number, extra: Partial<ProductoPos> = {}) =>
  ({ id, nombre: `Prod ${id}`, barcode: null, sku: null, stockActual: 5, ...extra }) as ProductoPos

const catalogo = (n: number) => Array.from({ length: n }, (_, i) => p(i + 1))

function pintar(items: ProductoPos[], cantidades: Record<string, number> = {}): string {
  return renderToStaticMarkup(
    createElement(
      I18nextProvider,
      { i18n },
      createElement(ProductGrid, { items, onAdd: () => {}, cantidades }),
    ),
  )
}

describe('ProductGrid: la grilla de la caja pinta por partes', () => {
  it('con 300 productos pinta 60 al inicio y ofrece «Ver más» (botón de 44 px)', () => {
    const html = pintar(catalogo(300))
    expect(html).toContain('>Prod 60<')
    expect(html).not.toContain('>Prod 61<')
    expect(html).toContain('>Ver más<')
    expect(html).toContain('min-h-11')
  })

  it('con 60 o menos pinta todo y no muestra el botón', () => {
    const html = pintar(catalogo(60))
    expect(html).toContain('>Prod 60<')
    expect(html).not.toContain('Ver más')
  })

  it('«Ver más» suma 60 sin pasarse del total: se llega a todo el catálogo', () => {
    expect(POS_GRILLA_PASO).toBe(60)
    let visibles = visiblesTrasVerMas(60, 300)
    expect(visibles).toBe(120)
    visibles = visiblesTrasVerMas(visibles, 300)
    expect(visibles).toBe(180)
    visibles = visiblesTrasVerMas(visibles, 300)
    expect(visibles).toBe(240)
    visibles = visiblesTrasVerMas(visibles, 300)
    expect(visibles).toBe(300)
    expect(visiblesTrasVerMas(300, 300)).toBe(300)
    expect(visiblesTrasVerMas(60, 130)).toBe(120)
    expect(visiblesTrasVerMas(120, 130)).toBe(130)
  })

  it('cambiar de categoría o búsqueda (otra lista) vuelve a 60; sumar una unidad (misma lista) no reinicia', () => {
    const categoria = catalogo(300)
    expect(visiblesGrilla(categoria, catalogo(300), 180)).toBe(60)
    expect(visiblesGrilla(categoria, categoria, 180)).toBe(180)
  })

  it('el botón «Ver más» existe en los tres idiomas', async () => {
    const items = catalogo(300)
    await i18n.changeLanguage('es')
    expect(pintar(items)).toContain('>Ver más<')
    await i18n.changeLanguage('en')
    expect(pintar(items)).toContain('>See more<')
    await i18n.changeLanguage('pt')
    expect(pintar(items)).toContain('>Ver mais<')
    await i18n.changeLanguage('es')
  })

  it('la foto sale liviana: srcset solo con anchos del proxy y sizes de la cuadrícula, alt vacío', () => {
    const conFoto = p(1, {
      imagenPrincipalUrl: 'https://objectstorage.us-ashburn-1.oraclecloud.com/n/ns/b/hotclick-media/o/productos/foto.jpg',
    })
    const html = pintar([conFoto])
    expect(html).toContain('alt=""')
    const anchos = [...html.matchAll(/ (\d+)w/g)].map((m) => Number(m[1]))
    expect(anchos.length).toBeGreaterThan(0)
    expect(anchos.every((a) => (ANCHOS_PROXY as readonly number[]).includes(a))).toBe(true)
    expect(html).toContain('sizes="(min-width: 1280px) 140px')
  })

  it('sin foto conserva el recuadro con el ícono', () => {
    const html = pintar([p(1)])
    expect(html).toContain('<svg')
    expect(html).not.toContain('<img')
  })

  it('sin productos conserva el aviso de la categoría vacía', () => {
    expect(pintar([])).not.toContain('<button')
  })

  it('TarjetaPos va envuelta en memo: tocar una tarjeta solo redibuja esa', () => {
    expect(typeof TarjetaPos).toBe('object')
    expect(typeof (TarjetaPos as unknown as { type?: unknown }).type).toBe('function')
  })
})

describe('handleAdd del buscador POS (tarjeta de la grilla)', () => {
  function Sonda({ onAdd, captura }: {
    onAdd: (p: ProductoPos) => void
    captura: (r: ReturnType<typeof usePOSProductSearch>) => void
  }) {
    captura(usePOSProductSearch(onAdd))
    return null
  }

  it('respeta el stock y delega en onAdd (vía onAddRef)', () => {
    let retorno: ReturnType<typeof usePOSProductSearch> | undefined
    const onAdd = vi.fn()
    renderToStaticMarkup(createElement(Sonda, { onAdd, captura: (r) => { retorno = r } }))
    retorno!.handleAdd(p(1, { stockActual: 3 }))
    expect(onAdd).toHaveBeenCalledTimes(1)
    retorno!.handleAdd(p(2, { stockActual: 0 }))
    expect(onAdd).toHaveBeenCalledTimes(1)
  })
})
