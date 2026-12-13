import type { Page } from '@playwright/test'

/**
 * API simulada y fija para las pruebas de fidelidad: los mismos datos en cada corrida, así las medidas y las
 * capturas no dependen de la base. Las fotos son un PNG de 1×1 (se enmascaran en las capturas).
 */

const PNG_1X1 = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==', 'base64')
const FOTO = (id: number) => `/fidelidad-foto/${id}.png`

const CATEGORIAS = [
  { id: 1, nombreCategoria: 'Hogar' }, { id: 2, nombreCategoria: 'Cocina' }, { id: 3, nombreCategoria: 'Ropa' },
  { id: 4, nombreCategoria: 'Belleza' }, { id: 5, nombreCategoria: 'Tecnología' }, { id: 6, nombreCategoria: 'Regalos' },
]

const TIENDAS = ['Café de la Finca', 'Barro y Fuego', 'Hilo Tico', 'Casa Verde', 'Dulce Pura Vida']
const slug = (n: string) => n.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/[^a-z0-9]+/g, '-')

const producto = (id: number) => {
  const cat = CATEGORIAS[id % CATEGORIAS.length]
  const tienda = TIENDAS[id % TIENDAS.length]
  return {
    id, nombreProducto: `Producto ${id}`, precioVenta: 5000 + id * 250, stockActual: 5, categoriaId: cat.id,
    imagenPrincipalUrl: FOTO(id), categoria: cat, empresaNombre: tienda, empresaSlug: slug(tienda),
    destacado: id % 6 === 0, enOferta: false, precioOferta: null,
    fechaCreacion: `2026-12-${String(1 + (id % 12)).padStart(2, '0')}T10:00:00`,
  }
}
export const CATALOGO = Array.from({ length: 48 }, (_, i) => producto(i + 1))

const NEGOCIOS = TIENDAS.map((nombre, i) => ({
  slug: slug(nombre), nombre, categoria: 'Comida', provincia: ['San José', 'Heredia', 'Cartago', 'Alajuela', 'Limón'][i],
  logoUrl: '', fotoPortada: '', plan: 'EMPRENDEDOR', productos: 10,
}))

const PROVINCIAS = [
  { slug: 'san-jose', nombre: 'San José', tiendas: [NEGOCIOS[0], NEGOCIOS[1]] },
  { slug: 'heredia', nombre: 'Heredia', tiendas: [NEGOCIOS[2]] },
  { slug: 'cartago', nombre: 'Cartago', tiendas: [NEGOCIOS[3]] },
  { slug: 'limon', nombre: 'Limón', tiendas: [NEGOCIOS[4]] },
].map((p) => ({ ...p, tiendas: p.tiendas.map((t) => ({ slug: t.slug, nombre: t.nombre, tagline: 'Hecho en Costa Rica', logoUrl: '' })) }))

const contenido = (id: number, tipo: string, titulo: string) => ({
  id, tipo, titulo, intro: 'Un recorrido corto por el taller.', pasos: ['Primero', 'Después'], imagenes: [FOTO(100 + id)],
  videoUrl: null, videoArchivoUrl: null, posterUrl: FOTO(200 + id), vistas: 10, publicadoEn: '2026-12-01T10:00:00',
  tienda: { slug: NEGOCIOS[0].slug, nombre: NEGOCIOS[0].nombre, logoUrl: null, categoriaNegocio: 'Comida', estiloTienda: null },
  productos: [],
})
const CONTENIDOS = [contenido(1, 'CONSEJO', 'Cómo tostamos el café'), contenido(2, 'HISTORIA', 'La historia del taller')]

/** Simula la API pública y deja el navegador sin avisos (cookies aceptadas, sin mensajes de bienvenida). */
export async function simularApi(page: Page) {
  await page.route('**/fidelidad-foto/**', (route) => route.fulfill({ status: 200, contentType: 'image/png', body: PNG_1X1 }))
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    const path = url.pathname
    const json = (body: unknown, status = 200) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) })
    if (path.endsWith('/public/negocios/destacados')) return json(NEGOCIOS.slice(0, 3))
    if (path.endsWith('/public/negocios')) return json(NEGOCIOS)
    if (path.endsWith('/public/seo/provincias')) return json(PROVINCIAS)
    if (path.endsWith('/categorias/publicas/con-productos')) {
      return json(CATEGORIAS.map((c) => ({ id: c.id, nombre: c.nombreCategoria, cantidad: 8, fotoUrl: FOTO(300 + c.id) })))
    }
    if (path.endsWith('/categorias/publicas'))return json({ success: true, data: CATEGORIAS })
    if (path.endsWith('/productos/destacados')) return json({ success: true, data: CATALOGO.filter((p) => p.destacado) })
    if (/\/productos$/.test(path)) {
      const pagina = Number(url.searchParams.get('page') ?? 0)
      const size = Number(url.searchParams.get('size') ?? 24)
      return json({ success: true, data: { content: CATALOGO.slice(pagina * size, (pagina + 1) * size), totalElements: CATALOGO.length, totalPages: Math.ceil(CATALOGO.length / size), number: pagina, size } })
    }
    if (path === '/api/public/contenido') return json({ success: true, message: 'ok', data: { items: CONTENIDOS, total: CONTENIDOS.length, page: 0, totalPages: 1 } })
    if (path.startsWith('/api/public/contenido')) return json({ success: false, message: 'No encontrado' }, 404)
    return json({ success: true, data: [] })
  })
  await page.addInitScript(() => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-mm-v1-off', '1')
  })
}

/** Espera a que no haya cargas pendientes ni animaciones de entrada antes de medir o capturar. */
export async function esperarPantallaQuieta(page: Page) {
  // Un servicio de terceros que sigue pidiendo no debe colgar la prueba: se espera la red quieta como mucho 15 s.
  await page.waitForLoadState('networkidle', { timeout: 15_000 }).catch(() => undefined)
  await page.evaluate(() => document.fonts.ready.then(() => undefined))
  // Solo las animaciones que terminan (un cargador infinito no se espera).
  await page.evaluate(() => Promise.all(document.getAnimations()
    .filter((a) => a.effect?.getComputedTiming().iterations !== Infinity)
    .map((a) => a.finished.catch(() => undefined))).then(() => undefined))
}
