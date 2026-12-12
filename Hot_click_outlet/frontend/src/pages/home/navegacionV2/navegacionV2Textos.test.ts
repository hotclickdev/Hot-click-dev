import { afterAll, describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import i18n from '@/i18n'

const aqui = dirname(fileURLToPath(import.meta.url))
const src = resolve(aqui, '../../..')
const leer = (rel: string) => readFileSync(resolve(src, rel), 'utf8')

/** Revisión Mixto 4 (D-02, D-07, D-08, D-09). */
describe('navegación v2: textos, plurales y bandera de la ficha', () => {
  afterAll(async () => { await i18n.changeLanguage('es') })

  it.each([
    ['es', '1 producto', '2 productos', '1 vista'],
    ['en', '1 product', '2 products', '1 view'],
    ['pt', '1 produto', '2 produtos', '1 visualização'],
  ])('D-08 %s: plural correcto', async (lng, uno, dos, vista) => {
    await i18n.changeLanguage(lng)
    expect(i18n.t('navegacionV2.productos.cantidad', { count: 1 })).toBe(uno)
    expect(i18n.t('navegacionV2.productos.cantidad', { count: 2 })).toBe(dos)
    expect(i18n.t('navegacionV2.explorar.productosTienda', { count: 1 })).toBe(uno)
    expect(i18n.t('navegacionV2.explorar.vistas', { count: 1 })).toBe(vista)
    expect(i18n.t('navegacionV2.contenido.vistas', { count: 1 })).toBe(vista)
  })

  it('D-07: el error de carga de Productos sale traducido', async () => {
    expect(leer('pages/home/navegacionV2/VistaProductos.tsx')).not.toContain('No pudimos cargar')
    await i18n.changeLanguage('en')
    expect(i18n.t('navegacionV2.productos.errorCarga')).toMatch(/couldn't load the products/)
  })

  it('D-09: el ícono de reproducir no usa un color suelto', () => {
    expect(leer('pages/contenido/ReproductorContenido.tsx')).not.toMatch(/fill="#[0-9a-fA-F]{3,6}"/)
  })

  it.each([
    'pages/ProductDetailPage.tsx',
    'pages/producto/ProductInfo.tsx',
    'pages/producto/ProductoCabecera.tsx',
    'pages/tienda/TiendaHomePage.tsx',
    'pages/tienda/TiendaProductoPage.tsx',
    'prototipo/compartido/DatosNegocioPage.tsx',
  ])('D-02: %s depende de la bandera de la ficha, no de la navegación', (rel) => {
    const fuente = leer(rel)
    expect(fuente).toContain('fichaV2Activa')
    expect(fuente).not.toContain('navegacionV2Activa')
  })
})
