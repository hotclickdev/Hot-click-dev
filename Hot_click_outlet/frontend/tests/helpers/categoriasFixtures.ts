import type { Page, Route } from '@playwright/test'

/** Datos falsos del catálogo por categorías (nada sale a la red: todo `/api/**` y las fotos van mockeados). */

type CategoriaMock = { id: number; nombre: string; slug: string; color: string }

export const CATEGORIAS: CategoriaMock[] = [
  { id: 7, nombre: 'Tecnología y Accesorios', slug: 'tecnologia-y-accesorios', color: '#9DB4D8' },
  { id: 8, nombre: 'Hogar y Decoración', slug: 'hogar-y-decoracion', color: '#D8C3A5' },
  { id: 9, nombre: 'Ropa y Moda', slug: 'ropa-y-moda', color: '#C9A9C4' },
  { id: 10, nombre: 'Belleza y Cuidado Personal', slug: 'belleza-y-cuidado-personal', color: '#E3B7B7' },
  { id: 11, nombre: 'Mascotas', slug: 'mascotas', color: '#A9C9B2' },
  { id: 12, nombre: 'Velas de Doña Ana', slug: 'velas-de-dona-ana', color: '#E0CFA0' },
]

const NOMBRES: Record<string, string[]> = {
  'tecnologia-y-accesorios': ['Mouse gamer RGB', 'Audífonos inalámbricos', 'Teclado mecánico', 'Cargador USB-C 65 W', 'Soporte para laptop'],
  'hogar-y-decoracion': ['Silla de comedor', 'Lámpara de mesa', 'Juego de sábanas', 'Maceta de cerámica'],
  'ropa-y-moda': ['Camisa de lino', 'Tenis urbanos', 'Vestido floreado'],
  'belleza-y-cuidado-personal': ['Jabón artesanal', 'Crema de manos'],
  mascotas: ['Cama para perro', 'Rascador para gato'],
  'velas-de-dona-ana': ['Vela de vainilla'],
}

const TIENDAS = [
  { slug: 'ticotech', nombre: 'TicoTech Cartago', provincia: 'Cartago', calificacion: 4.8, resenas: 12 },
  { slug: 'casa-verde', nombre: 'Casa Verde', provincia: 'Heredia', calificacion: null, resenas: 0 },
  { slug: 'taller-luna', nombre: 'Taller Luna', provincia: '', calificacion: 4.5, resenas: 1 },
]

const foto = (nombre: string) => `https://fotos.test/${encodeURIComponent(nombre)}.svg`

export const PRODUCTOS = CATEGORIAS.flatMap((c) => NOMBRES[c.slug].map((nombre, i) => ({
  id: c.id * 100 + i,
  nombreProducto: nombre,
  precioVenta: 4500 + i * 7000,
  stockActual: 5,
  imagenPrincipalUrl: foto(`${c.slug}-${i}`),
  categoriaId: c.id,
  categoriaNombre: c.nombre,
  categoria: { id: c.id, nombreCategoria: c.nombre },
  empresaNombre: TIENDAS[i % TIENDAS.length].nombre,
  empresaSlug: TIENDAS[i % TIENDAS.length].slug,
})))

const productosDe = (id: number) => PRODUCTOS.filter((p) => p.categoriaId === id)

function detalle(c: CategoriaMock) {
  const propios = productosDe(c.id)
  const negocios = TIENDAS
    .map((t) => ({ ...t, logoUrl: '', productos: propios.filter((p) => p.empresaSlug === t.slug).length }))
    .filter((t) => t.productos > 0)
  return { id: c.id, slug: c.slug, nombre: c.nombre, fotoUrl: foto(c.slug), productos: propios.length, totalNegocios: negocios.length, negocios }
}

const json = (route: Route, data: unknown, status = 200) => route.fulfill({
  status, contentType: 'application/json', body: JSON.stringify({ success: status < 400, data }),
})

const pagina = (content: unknown[]) => ({ content, totalElements: content.length, totalPages: 1, number: 0, size: 50 })

type OpcionesMock = {
  /** Categoría global sin productos (estado vacío). */
  vacia?: { slug: string; nombre: string }
  tema?: 'light' | 'dark'
}

function respuestaApi(route: Route, { vacia }: OpcionesMock) {
  const url = new URL(route.request().url())
  const ruta = url.pathname
  if (ruta.endsWith('/categorias/publicas/con-productos')) {
    return json(route, CATEGORIAS.map((c) => ({
      id: c.id, nombre: c.nombre, slug: c.slug, cantidad: productosDe(c.id).length, fotoUrl: foto(c.slug), negocios: detalle(c).totalNegocios,
    })))
  }
  const slug = /\/categorias\/publicas\/([^/]+)$/.exec(ruta)?.[1]
  if (slug) {
    if (slug === vacia?.slug) return json(route, { id: 99, slug, nombre: vacia.nombre, fotoUrl: null, productos: 0, totalNegocios: 0, negocios: [] })
    const categoria = CATEGORIAS.find((c) => c.slug === slug)
    return categoria ? json(route, detalle(categoria)) : json(route, null, 404)
  }
  if (ruta.endsWith('/categorias/publicas') || ruta.endsWith('/categorias')) {
    return json(route, CATEGORIAS.map((c) => ({ id: c.id, nombreCategoria: c.nombre, slug: c.slug, padreId: null })))
  }
  if (ruta.endsWith('/api/productos')) {
    const filtro = url.searchParams.get('categoria')
    if (filtro === null) return json(route, pagina(PRODUCTOS))
    if (filtro === vacia?.slug) return json(route, pagina([]))
    const categoria = CATEGORIAS.find((c) => c.slug === filtro)
    return categoria ? json(route, pagina(productosDe(categoria.id))) : json(route, null, 404)
  }
  return json(route, [])
}

/** Foto falsa: un color por categoría, para distinguirlas en las capturas. */
function respuestaFoto(route: Route) {
  const url = decodeURIComponent(route.request().url())
  const color = CATEGORIAS.find((c) => url.includes(c.slug))?.color ?? '#C8CDD6'
  return route.fulfill({
    contentType: 'image/svg+xml',
    body: `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 500"><rect width="800" height="500" fill="${color}"/><circle cx="560" cy="230" r="150" fill="#fff" opacity=".35"/><rect x="120" y="220" width="280" height="190" rx="24" fill="#fff" opacity=".45"/></svg>`,
  })
}

export async function mockCategorias(page: Page, opciones: OpcionesMock = {}) {
  await page.route('**/api/**', (route) => respuestaApi(route, opciones))
  await page.route(/fotos\.test|image-proxy/, respuestaFoto)
  await page.addInitScript((tema) => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-promo-seen', String(Date.now()))
    localStorage.setItem('hotclick-ui', JSON.stringify({ state: { theme: tema }, version: 0 }))
  }, opciones.tema ?? 'light')
}
