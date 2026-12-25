import { readFile } from 'node:fs/promises'
import { test, expect, type Page, type Route } from '@playwright/test'

/**
 * Importar productos (VITE_FF_IMPORTAR_PRODUCTOS, encendido en el servidor Vite de playwright.config.ts) con API
 * simulada: el «servidor» guarda lo que crea, así se comprueba que un reintento no duplica.
 */
test.use(process.env.CI ? {} : { channel: 'chrome' })

type ProductoCreado = { id: number; nombreProducto: string; precioVenta: number; barcode: string | null }
type Envio = { nombreProducto: string; precioVenta: number; stockActual: number; categoriaId: number; barcode: string | null; visibleCatalogo: boolean }
type Servidor = {
  catalogo: ProductoCreado[]
  envios: Envio[][]
  /** Número de envío (desde 0) que se corta después de crear esa cantidad de productos. */
  corte?: { envio: number; crea: number }
}

const json = (route: Route, status: number, cuerpo: unknown) =>
  route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(cuerpo) })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

function sesion(rolEquipo: string, capacidades: string[]) {
  return {
    state: {
      token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'EMPRENDEDOR' }),
      refreshToken: null, userId: 1, userEmail: 'vendedor@hotclick.test', userRole: 'EMPRENDEDOR', userName: 'Vendedor',
      empresaId: 1, empresaSlug: 'demo', empresaNombre: 'Demo', permissions: [], roles: ['EMPRENDEDOR'], rolEquipo, capacidades,
    },
    version: 0,
  }
}

async function prepararApi(page: Page, servidor: Servidor) {
  await page.route('**/api/**', (route) => json(route, 200, { success: true, data: [] }))
  await page.route('**/api/categorias', (route) =>
    json(route, 200, { success: true, data: [{ id: 1, nombreCategoria: 'Ropa' }, { id: 2, nombreCategoria: 'Música' }] }))
  await page.route('**/api/productos/admin/todos**', (route) => {
    const url = new URL(route.request().url())
    const pagina = Number(url.searchParams.get('page'))
    const size = Number(url.searchParams.get('size'))
    return json(route, 200, {
      success: true,
      data: {
        content: servidor.catalogo.slice(pagina * size, (pagina + 1) * size),
        totalPages: Math.max(1, Math.ceil(servidor.catalogo.length / size)),
        totalElements: servidor.catalogo.length,
      },
    })
  })
  await page.route('**/api/productos/bulk', (route) => {
    const lote = route.request().postDataJSON() as Envio[]
    const corta = servidor.corte?.envio === servidor.envios.length
    servidor.envios.push(lote)
    for (const p of corta ? lote.slice(0, servidor.corte?.crea) : lote) {
      servidor.catalogo.push({ id: servidor.catalogo.length + 1, nombreProducto: p.nombreProducto, precioVenta: p.precioVenta, barcode: p.barcode })
    }
    if (corta) return route.abort('connectionreset')
    return json(route, 200, { success: true, message: `Importados: ${lote.length} productos`, data: { ok: lote.length, errors: 0 } })
  })
}

async function entrar(page: Page, servidor: Servidor, opciones: { rol?: string; capacidades?: string[]; idioma?: string; ruta?: string } = {}) {
  const { rol = 'EDITOR', capacidades = ['pos', 'pedidos', 'productos', 'stock', 'clientes', 'editar'], idioma = 'es' } = opciones
  await prepararApi(page, servidor)
  await page.addInitScript(({ auth, lang }) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
    localStorage.setItem('hotclick-ui', JSON.stringify({ state: { language: lang }, version: 0 }))
  }, { auth: sesion(rol, capacidades), lang: idioma })
  await page.goto(opciones.ruta ?? '/emprendedor/productos/importar', { waitUntil: 'domcontentloaded' })
}

const subir = (page: Page, nombre: string, contenido: Buffer) =>
  page.getByTestId('importar-input').setInputFiles({ name: nombre, mimeType: 'text/csv', buffer: contenido })

const csvDe = (cantidad: number) =>
  Buffer.from(`Nombre;Precio;Stock;Categoría\n${Array.from({ length: cantidad }, (_, i) => `Producto ${i + 1};1.500;2;Ropa`).join('\n')}\n`)

test.describe('Importar productos', () => {
  test('de Mis Productos al resumen: Windows-1252, filas malas, duplicados y descarga', async ({ page }) => {
    const servidor: Servidor = { catalogo: [{ id: 1, nombreProducto: 'Viejo', precioVenta: 1, barcode: '74410009' }], envios: [] }
    await entrar(page, servidor, { ruta: '/emprendedor/productos' })
    await page.getByRole('link', { name: 'Importar productos (CSV o Excel)' }).click()
    await expect(page.getByRole('heading', { level: 1, name: 'Importar productos' })).toBeVisible()

    const texto = [
      'Artículo;Precio de venta;Existencias;Código;Código de barras;Categoría',
      // Excel guarda «₡» como «?» en Windows-1252.
      '"Cañón; grande";?1.500,50;3;A1;74410001;musica',
      'Gorra;gratis;1;A2;;Ropa',
      'Guitarra;9000;1;a1;;Ropa',
      'Tambor;8000;;A4;74410009;Música',
    ].join('\r\n')
    await subir(page, 'lista.csv', Buffer.from(texto, 'latin1'))

    await expect(page.getByRole('heading', { name: 'Revisá las columnas' })).toBeFocused()
    await expect(page.getByLabel(/^Nombre/)).toHaveValue('0')
    await expect(page.getByLabel('Código de barras')).toHaveValue('4')
    await expect(page.getByLabel('SKU')).toHaveValue('3')
    await page.getByRole('button', { name: 'Revisar productos' }).click()

    const tabla = page.getByRole('region', { name: 'Vista previa de los productos' })
    await expect(tabla.getByRole('row', { name: /Cañón; grande/ })).toContainText('El precio se redondea a ₡1.501')
    await expect(tabla.getByRole('row', { name: /Gorra/ })).toContainText('No entendemos el precio «gratis»')
    await expect(tabla.getByRole('row', { name: /Guitarra/ })).toContainText('El SKU «a1» ya está en la fila 2')
    await page.getByRole('button', { name: 'Con errores (2)' }).click()
    await expect(tabla.getByRole('row')).toHaveCount(3)

    await page.getByRole('button', { name: 'Importar 2 productos' }).click()
    await expect(page.getByRole('heading', { name: 'Importación terminada' })).toBeFocused()
    // El tambor ya existía por código de barras: se avisa y no se envía.
    await expect(page.getByText('Fila 5, Tambor: Ya tenés un producto con ese código de barras.')).toBeVisible()
    expect(servidor.envios).toHaveLength(1)
    expect(servidor.envios[0]).toHaveLength(1)
    expect(servidor.envios[0][0]).toMatchObject({
      nombreProducto: 'Cañón; grande', precioVenta: 1501, stockActual: 3, categoriaId: 2, barcode: '74410001', visibleCatalogo: true,
    })

    const descarga = page.waitForEvent('download')
    await page.getByRole('button', { name: 'Descargar resumen' }).click()
    const archivo = await descarga
    expect(archivo.suggestedFilename()).toBe('resumen-importacion.csv')
    const resumen = await readFile(await archivo.path(), 'utf8')
    expect(resumen.trim().split('\r\n')).toHaveLength(5)
    expect(resumen).toContain('Con errores en el archivo;No entendemos el precio «gratis».')
  })

  test('se corta a medio lote: al continuar no repite lo que ya se creó', async ({ page }) => {
    const servidor: Servidor = { catalogo: [], envios: [], corte: { envio: 1, crea: 30 } }
    await entrar(page, servidor)
    await subir(page, 'grande.csv', csvDe(450))
    await page.getByRole('button', { name: 'Revisar productos' }).click()
    await expect(page.getByText('Página 1 de 9')).toBeVisible()
    await page.getByRole('button', { name: 'Importar 450 productos' }).click()

    await expect(page.getByRole('alert').filter({ hasText: 'Se cortó la conexión' })).toBeVisible()
    await expect(page.getByRole('progressbar')).toHaveAttribute('aria-valuetext', '200 de 450 productos procesados')
    await page.getByRole('button', { name: 'Continuar con 250 productos' }).click()

    await expect(page.getByRole('heading', { name: 'Importación terminada' })).toBeVisible({ timeout: 30_000 })
    await expect(page.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '100')
    expect(servidor.envios.map((e) => e.length)).toEqual([200, 200, 200, 20])
    expect(servidor.catalogo).toHaveLength(450)
    expect(new Set(servidor.catalogo.map((p) => p.nombreProducto)).size).toBe(450)
  })

  test('la plantilla de Excel vuelve a entrar y su fila de ejemplo no se importa', async ({ page }) => {
    await entrar(page, { catalogo: [], envios: [] })
    const descarga = page.waitForEvent('download')
    await page.getByRole('button', { name: 'Descargar plantilla Excel' }).click()
    const archivo = await descarga
    expect(archivo.suggestedFilename()).toBe('plantilla-productos.xlsx')
    await subir(page, 'plantilla-productos.xlsx', await readFile(await archivo.path()))
    await page.getByRole('button', { name: 'Revisar productos' }).click()
    await expect(page.getByRole('row', { name: /Ejemplo: Camiseta azul/ })).toContainText('Es la fila de ejemplo de la plantilla.')
    await expect(page.getByRole('button', { name: 'Importar 0 productos' })).toBeDisabled()
  })

  test('un archivo que no sirve da un mensaje claro y deja elegir otro', async ({ page }) => {
    await entrar(page, { catalogo: [], envios: [] })
    await subir(page, 'lista.pdf', Buffer.from('x'))
    await expect(page.getByRole('alert')).toHaveText('Ese tipo de archivo no sirve. Usá un .csv o un .xlsx.')
    await subir(page, 'lista.csv', csvDe(1))
    await expect(page.getByRole('heading', { name: 'Revisá las columnas' })).toBeVisible()
  })

  test('el lector no ve la entrada y la URL directa lo devuelve a la lista', async ({ page }) => {
    await entrar(page, { catalogo: [], envios: [] }, { rol: 'LECTOR', capacidades: ['pedidos', 'productos', 'stock', 'clientes'] })
    await expect(page).toHaveURL(/\/emprendedor\/productos$/)
    await expect(page.getByRole('heading', { name: 'Mis Productos' })).toBeVisible()
    await expect(page.getByRole('link', { name: /Importar productos/ })).toHaveCount(0)
  })

  test('celular de 390 px: el motivo del error se lee sin desplazar la tabla', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
    await entrar(page, { catalogo: [], envios: [] })
    await subir(page, 'lista.csv', Buffer.from('Nombre;Precio;Stock;Categoría\nGorra;gratis;1;Ropa\nCamiseta azul;12.500;1;Ropa\n'))
    await page.getByRole('button', { name: 'Revisar productos' }).click()
    const motivo = page.getByText('No entendemos el precio «gratis».').filter({ visible: true })
    await expect(motivo).toHaveCount(1)
    await motivo.scrollIntoViewIfNeeded()
    const caja = await motivo.boundingBox()
    expect(caja && caja.x >= 0 && caja.x + caja.width <= 390).toBe(true)
    const tabla = page.getByRole('region', { name: 'Vista previa de los productos' })
    expect(await tabla.evaluate((el) => el.scrollWidth - el.clientWidth)).toBeLessThanOrEqual(0)
  })

  for (const [idioma, titulo, columnas] of [['en', 'Import products', 'Check the columns'], ['pt', 'Importar produtos', 'Confira as colunas']]) {
    test(`celular de 390 px en ${idioma}: con teclado y sin desborde`, async ({ page }) => {
      await page.setViewportSize({ width: 390, height: 844 })
      await entrar(page, { catalogo: [], envios: [] }, { idioma })
      await expect(page.getByRole('heading', { level: 1, name: titulo })).toBeVisible()
      await subir(page, 'lista.csv', csvDe(3))
      await expect(page.getByRole('heading', { name: columnas })).toBeFocused()
      await page.getByRole('button', { name: idioma === 'en' ? 'Review products' : 'Revisar produtos' }).press('Enter')
      await expect(page.getByRole('table')).toBeVisible()
      const sobra = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
      expect(sobra).toBeLessThanOrEqual(0)
      await page.getByRole('button', { name: idioma === 'en' ? 'Import 3 products' : 'Importar 3 produtos' }).press('Enter')
      await expect(page.getByRole('heading', { name: idioma === 'en' ? 'Import finished' : 'Importação concluída' })).toBeFocused()
    })
  }
})
