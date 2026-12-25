import { test, expect, type Page, type Route } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

const PRODUCTOS = [
  { id: 1, nombre: 'Camisa roja', precio: 8500, precioVenta: 8500, barcode: '7501031311309', sku: 'CAM-R', stock: 5, visibleCatalogo: true },
  { id: 2, nombre: 'Gorra azul', precio: 4000, precioVenta: 4000, barcode: null, sku: 'GOR-1', stock: 2, visibleCatalogo: true },
  { id: 3, nombre: 'Producto sin código', precio: 1000, precioVenta: 1000, barcode: null, sku: null, stock: 1, visibleCatalogo: true },
]

type Opciones = { status?: number; plan?: string; productos?: Record<string, unknown>[] }

async function entrar(page: Page, { status: productosStatus = 200, plan = 'EMPRENDEDOR', productos = PRODUCTOS }: Opciones = {}) {
  await page.route('**/api/**', async (route: Route) => {
    const url = new URL(route.request().url())
    const path = url.pathname
    const json = (data: unknown, status = 200) =>
      route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ success: status < 400, data }) })
    if (path.includes('/tenant/info')) return json({ planNombre: plan, features: {} })
    if (path.includes('/productos/admin/todos')) {
      // Igual que el servidor: páginas de 100 como máximo.
      const desde = Number(url.searchParams.get('page') ?? 0) * 100
      return productosStatus === 200 ? json({ content: productos.slice(desde, desde + 100) }) : json(null, productosStatus)
    }
    return json([])
  })
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
  }, {
    state: {
      token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'EMPRENDEDOR' }),
      refreshToken: null,
      userId: 1,
      userEmail: 'emprendedor@hotclick.test',
      userRole: 'EMPRENDEDOR',
      userName: 'Emprendedor',
      empresaId: 1,
      empresaSlug: 'demo',
      empresaNombre: 'Demo',
      permissions: [],
      roles: ['EMPRENDEDOR'],
      correoVerificado: true,
    },
    version: 0,
  })
}

/** Páginas de un PDF: cantidad y tamaño en milímetros de la primera. */
function paginasPdf(pdf: Buffer) {
  const texto = pdf.toString('latin1')
  const caja = /\/MediaBox\s*\[\s*0\s+0\s+([\d.]+)\s+([\d.]+)/.exec(texto)
  const mm = (pt?: string) => Math.round((Number(pt) * 25.4) / 72)
  return { cantidad: (texto.match(/\/Type\s*\/Page[^s]/g) ?? []).length, ancho: mm(caja?.[1]), alto: mm(caja?.[2]) }
}

test.describe('Etiquetas apagadas (E2E_FF_ETIQUETAS=false)', () => {
  test.skip(process.env.E2E_FF_ETIQUETAS !== 'false', 'Solo con el interruptor apagado')

  test('ni fila en Opciones ni pantalla', async ({ page }) => {
    await entrar(page)
    await page.goto('/emprendedor/opciones')
    await expect(page.getByRole('link', { name: 'Mis bodegas' })).toBeVisible()
    await expect(page.getByRole('link', { name: 'Etiquetas y códigos de barras' })).toHaveCount(0)
    await page.goto('/emprendedor/etiquetas')
    await page.waitForLoadState('networkidle')
    await expect(page.getByRole('heading', { name: 'Etiquetas de producto' })).toHaveCount(0)
  })
})

test.describe('Etiquetas de producto (VITE_FF_ETIQUETAS)', () => {
  test.skip(process.env.E2E_FF_ETIQUETAS === 'false', 'Necesita el interruptor encendido')

  test('la cantidad se puede borrar y volver a escribir', async ({ page }) => {
    await entrar(page)
    await page.goto('/emprendedor/etiquetas')
    await page.getByRole('checkbox', { name: 'Seleccionar Camisa roja' }).check()
    const cantidad = page.getByRole('spinbutton', { name: 'Cantidad de etiquetas de Camisa roja' })
    await cantidad.press('Backspace')
    await expect(cantidad).toHaveValue('')
    await cantidad.press('3')
    await expect(cantidad).toHaveValue('3')
    await expect(page.getByTestId('etiquetas-total')).toHaveText('Total de etiquetas: 3')
    await cantidad.fill('500')
    await cantidad.blur()
    await expect(cantidad).toHaveValue('99')
  })

  test('hojas carta y A4: páginas exactas, sin hojas en blanco', async ({ page }, info) => {
    await entrar(page)
    await page.goto('/emprendedor/etiquetas')
    await page.getByRole('checkbox', { name: 'Seleccionar Camisa roja' }).check()
    await page.getByRole('spinbutton', { name: 'Cantidad de etiquetas de Camisa roja' }).fill('30')
    for (const [id, esperado] of [
      ['carta_3x10', { cantidad: 1, ancho: 216, alto: 279 }],
      ['a4_3x8', { cantidad: 2, ancho: 210, alto: 297 }],
      ['rollo60x40', { cantidad: 30, ancho: 60, alto: 40 }],
      ['rollo100x50', { cantidad: 30, ancho: 100, alto: 50 }],
    ] as const) {
      await page.getByLabel('Tamaño de etiqueta').selectOption(id)
      const pdf = await page.pdf({ preferCSSPageSize: true, path: info.outputPath(`${id}.pdf`) })
      expect(paginasPdf(pdf), id).toEqual(esperado)
    }
  })

  test('catálogo de más de 100 productos: aparecen todos', async ({ page }) => {
    const productos = Array.from({ length: 130 }, (_, i) => ({ id: i + 1, nombre: `Artículo ${i + 1}`, precioVenta: 1000, sku: `E1-${i + 1}` }))
    await entrar(page, { productos })
    await page.goto('/emprendedor/etiquetas')
    await expect(page.getByTestId('etiquetas-lista').getByRole('listitem')).toHaveCount(130)
  })

  test('avisa si el código es muy largo para el tamaño', async ({ page }) => {
    await entrar(page, { productos: [{ id: 1, nombre: 'Largo', precioVenta: 1000, sku: 'X'.repeat(30) }] })
    await page.goto('/emprendedor/etiquetas')
    const aviso = page.getByText('El código es muy largo para este tamaño', { exact: false })
    await expect(aviso).toBeVisible()
    await page.getByLabel('Tamaño de etiqueta').selectOption('rollo100x50')
    await expect(aviso).toHaveCount(0)
  })

  test('PYME: misma pantalla desde Opciones y PDF sin páginas de más', async ({ page }) => {
    await entrar(page, { plan: 'PYME' })
    await page.goto('/pyme/opciones')
    await page.getByRole('link', { name: 'Etiquetas y códigos de barras' }).click()
    await expect(page).toHaveURL(/\/pyme\/etiquetas$/)
    await page.getByRole('checkbox', { name: 'Seleccionar Gorra azul' }).check()
    expect(paginasPdf(await page.pdf({ preferCSSPageSize: true }))).toEqual({ cantidad: 1, ancho: 50, alto: 25 })
  })

  test('escritorio: elegir, cantidades, vista previa con código y PDF una etiqueta por página', async ({ page }, info) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await entrar(page)
    await page.goto('/emprendedor/etiquetas')
    await expect(page.getByRole('heading', { level: 1, name: 'Etiquetas de producto' })).toBeVisible()

    // Sin código: no se puede seleccionar y explica por qué.
    await expect(page.getByRole('checkbox', { name: 'Seleccionar Producto sin código' })).toBeDisabled()
    await expect(page.getByText('Sin código de barras ni SKU', { exact: false })).toBeVisible()
    await expect(page.getByRole('button', { name: 'Imprimir o guardar PDF' })).toBeDisabled()

    await page.getByRole('checkbox', { name: 'Seleccionar Camisa roja' }).check()
    await page.getByRole('spinbutton', { name: 'Cantidad de etiquetas de Camisa roja' }).fill('3')
    await page.getByRole('checkbox', { name: 'Seleccionar Gorra azul' }).check()
    await expect(page.getByTestId('etiquetas-total')).toHaveText('Total de etiquetas: 4')
    const previa = page.getByTestId('etiquetas-previa').getByRole('group')
    await expect(previa).toHaveCount(4)
    await expect(page.getByRole('img', { name: 'Código de barras 7501031311309' })).toHaveCount(3)
    await expect(page.getByRole('img', { name: 'Código de barras GOR-1' })).toHaveCount(1)
    await expect(previa.first()).toContainText('₡8.500')
    await page.screenshot({ path: info.outputPath('escritorio.png'), fullPage: true })

    // Cambiar a hoja A4 3 x 8 conserva las etiquetas.
    await page.getByLabel('Tamaño de etiqueta').selectOption('a4_3x8')
    await expect(previa).toHaveCount(4)

    // Rollo 50 x 25: el PDF de impresión trae una página por etiqueta y solo la hoja.
    await page.getByLabel('Tamaño de etiqueta').selectOption('rollo50x25')
    await page.emulateMedia({ media: 'print' })
    await expect(page.getByRole('heading', { level: 1 })).toBeHidden()
    const pdf = await page.pdf({ preferCSSPageSize: true, path: info.outputPath('rollo50x25.pdf') })
    expect(paginasPdf(pdf)).toEqual({ cantidad: 4, ancho: 50, alto: 25 })
  })

  test('buscar filtra y «Seleccionar todos» solo toma los que tienen código', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await entrar(page)
    await page.goto('/emprendedor/etiquetas')
    await page.getByRole('button', { name: 'Seleccionar todos' }).click()
    await expect(page.getByTestId('etiquetas-total')).toHaveText('Total de etiquetas: 2')
    await page.getByRole('button', { name: 'Quitar selección' }).click()
    await expect(page.getByTestId('etiquetas-total')).toHaveText('Total de etiquetas: 0')
    await page.getByLabel('Buscar producto').fill('gor-1')
    await expect(page.getByTestId('etiquetas-lista').getByRole('listitem')).toHaveCount(1)
    await page.getByLabel('Buscar producto').fill('zzz')
    await expect(page.getByText('Ningún producto coincide con la búsqueda.')).toBeVisible()
  })

  test('móvil 390 px: sin desbordes horizontales y operable', async ({ page }, info) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await entrar(page)
    await page.goto('/emprendedor/etiquetas')
    await page.getByRole('checkbox', { name: 'Seleccionar Gorra azul' }).check()
    await expect(page.getByTestId('etiquetas-previa').getByRole('group')).toHaveCount(1)
    await page.screenshot({ path: info.outputPath('movil.png'), fullPage: true })
    const desborde = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
    expect(desborde).toBeLessThanOrEqual(0)
  })

  test('error al cargar: avisa y permite reintentar', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await entrar(page, { status: 500 })
    await page.goto('/emprendedor/etiquetas')
    await expect(page.getByRole('alert')).toContainText('No se pudo cargar el catálogo')
    await expect(page.getByRole('button', { name: 'Reintentar' })).toBeVisible()
  })

  test('Opciones muestra la fila que lleva a la pantalla', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await entrar(page)
    await page.goto('/emprendedor/opciones')
    await page.getByRole('link', { name: 'Etiquetas y códigos de barras' }).click()
    await expect(page).toHaveURL(/\/emprendedor\/etiquetas$/)
  })
})
