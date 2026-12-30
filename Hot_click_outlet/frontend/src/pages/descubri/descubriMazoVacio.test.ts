import { describe, it, expect } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import i18n from '@/i18n'
import type { Producto } from '@/types/producto'
import type { GustosPerfil } from '@/utils/gustos'
import DescubriResultados from './DescubriResultados'
import { mazoAgotado } from './mazoAgotado'

const aqui = dirname(fileURLToPath(import.meta.url))
const producto = (id: number) =>
  ({ id, nombre: `P${id}`, precio: 1000, stock: 3, imagenUrl: 'https://x/y.jpg' }) as unknown as Producto
const perfilConVistos = (ids: number[]) =>
  ({ scores: new Map(), seen: Object.fromEntries(ids.map((id) => [String(id), 1])), selectedCategoryIds: [], selectedPriceBands: [] }) as unknown as GustosPerfil

// Los resultados se simulan con un negocio (ProductCard pide ToastProvider y no aporta a esta prueba).
const NEGOCIO = [{ slug: 'tienda-a', nombre: 'Tienda A' }]

function render(props: { conResultados: boolean; mazoAgotado?: boolean }) {
  const { conResultados, ...resto } = props
  return renderToStaticMarkup(
    createElement(MemoryRouter, null,
      createElement(DescubriResultados, {
        products: [],
        negocios: conResultados ? NEGOCIO : [],
        onSeguirDescubriendo: () => {},
        ...resto,
      })),
  )
}

describe('Descubrí · mazo vacío (H-91)', () => {
  it('mazoAgotado: true solo si ya se vieron todos los productos', () => {
    expect(mazoAgotado([], perfilConVistos([]))).toBe(true)
    expect(mazoAgotado([producto(1), producto(2)], perfilConVistos([1, 2]))).toBe(true)
    expect(mazoAgotado([producto(1), producto(2)], perfilConVistos([1]))).toBe(false)
  })

  it('con el mazo vacío y sin recomendaciones, la acción principal lleva al catálogo y no repite «Seguir descubriendo»', async () => {
    await i18n.changeLanguage('es')
    const html = render({ conResultados: false, mazoAgotado: true })
    expect(html).toContain('Todavía no hay recomendaciones')
    expect(html).not.toContain('Seguir descubriendo')
    expect(html).toContain('href="/categorias"')
    expect(html).toContain('Ver catálogo completo')
  })

  it('con el mazo vacío y resultados, el botón de arriba también lleva al catálogo', async () => {
    await i18n.changeLanguage('es')
    const html = render({ conResultados: true, mazoAgotado: true })
    expect(html).not.toContain('Seguir descubriendo')
    expect(html).toMatch(/<a[^>]*rounded-full[^>]*href="\/categorias"[^>]*>Ver catálogo completo<\/a>/)
  })

  it('con el mazo no vacío, «Seguir descubriendo» sigue igual (botón que rearma el mazo)', async () => {
    await i18n.changeLanguage('es')
    const vacio = render({ conResultados: false, mazoAgotado: false })
    expect(vacio).toMatch(/<button[^>]*>Seguir descubriendo<\/button>/)
    const conResultados = render({ conResultados: true })
    expect(conResultados).toMatch(/<button[^>]*>Seguir descubriendo<\/button>/)
  })

  it('la página pasa mazoAgotado y, si está agotado, navega a /categorias en vez de rearmar el mazo', () => {
    const pagina = readFileSync(resolve(aqui, '..', 'DescubriPage.tsx'), 'utf8')
    expect(pagina).toContain('mazoAgotado={agotado}')
    expect(pagina).toMatch(/if \(mazoAgotado\(products, loadGustos\(\)\)\) \{\s*navigate\('\/categorias'\)/)
  })
})
