import type { Page, Route } from '@playwright/test'
import { CATEGORIAS, PRODUCTOS, mockCategorias } from './categoriasFixtures'

/**
 * Datos falsos para «Encontrar»: los de categorías más marcas. Nada sale a la red: todo `/api/**` va simulado.
 * Marca 3 «Acme Tech» (tecnología, dos productos), marca 4 «Casa Nova» (un producto de hogar) y marca 5 «Sin Stock SA» (ninguno).
 */
export const MARCAS = [
  { id: 3, nombreMarca: 'Acme Tech', logoUrl: null },
  { id: 4, nombreMarca: 'Casa Nova', logoUrl: null },
]

const MARCA_DE: Record<number, number> = { 700: 3, 701: 3, 800: 4 }

export const PRODUCTOS_CON_MARCA = PRODUCTOS.map((p) => {
  const marcaId = MARCA_DE[p.id]
  const marca = MARCAS.find((m) => m.id === marcaId)
  return marca ? { ...p, marcaId, marcaNombre: marca.nombreMarca, marca: { id: marca.id, nombreMarca: marca.nombreMarca } } : p
})

const json = (route: Route, data: unknown, status = 200) => route.fulfill({
  status, contentType: 'application/json', body: JSON.stringify({ success: status < 400, data }),
})
const pagina = (content: unknown[]) => ({ content, totalElements: content.length, totalPages: 1, number: 0, size: 50 })

export async function mockEncontrar(page: Page, tema: 'light' | 'dark' = 'light') {
  await mockCategorias(page, { tema })
  // Registrada después: tiene prioridad sobre la de categorías y delega con `fallback()` lo que no le toca.
  await page.route('**/api/**', (route) => {
    const url = new URL(route.request().url())
    const ruta = url.pathname
    if (ruta.endsWith('/marcas/publicas')) return json(route, MARCAS)
    const porMarca = /\/productos\/marca\/(\d+)$/.exec(ruta)
    if (porMarca) return json(route, pagina(PRODUCTOS_CON_MARCA.filter((p) => (p as { marcaId?: number }).marcaId === Number(porMarca[1]))))
    const detalle = /\/api\/productos\/(\d+)$/.exec(ruta)
    if (detalle) {
      const p = PRODUCTOS_CON_MARCA.find((x) => x.id === Number(detalle[1]))
      return p ? json(route, p) : json(route, null, 404)
    }
    if (ruta.endsWith('/api/productos') || ruta.endsWith('/productos/destacados')) {
      const filtro = url.searchParams.get('categoria')
      const lista = filtro ? PRODUCTOS_CON_MARCA.filter((p) => CATEGORIAS.find((c) => c.slug === filtro)?.id === p.categoriaId) : PRODUCTOS_CON_MARCA
      return json(route, ruta.endsWith('destacados') ? lista.slice(0, 4) : pagina(lista))
    }
    return route.fallback()
  })
}

/** Cuenta los toques (clics reales del usuario) para medir los recorridos. */
export async function contarToques(page: Page) {
  await page.addInitScript(() => {
    ;(window as unknown as { __toques: number }).__toques = 0
    document.addEventListener('click', (e) => { if (e.isTrusted) (window as unknown as { __toques: number }).__toques += 1 }, true)
  })
}

export const toques = (page: Page) => page.evaluate(() => (window as unknown as { __toques: number }).__toques)
