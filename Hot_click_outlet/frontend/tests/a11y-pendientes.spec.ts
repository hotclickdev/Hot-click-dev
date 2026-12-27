import { existsSync } from 'node:fs'
import { test, expect, type Locator, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/**
 * Pendientes de accesibilidad del QA de la noche: objetivos táctiles de 44 px (N-043), contraste en tiendas con
 * tema de marca (N-050) y cuadre de caja con etiquetas y contraste (N-059).
 * axe-core no es dependencia del repo: con `AXE_PATH=<axe.min.js>` además se corre axe; sin él, solo lo de abajo.
 */
const AXE_PATH = process.env.AXE_PATH ?? ''

type Violacion = { id: string; nodes: { target: unknown[]; failureSummary?: string }[] }

async function sinViolacionesAxe(page: Page, selector: string, reglas: string[]) {
  if (!AXE_PATH) return
  expect(existsSync(AXE_PATH), `AXE_PATH no existe: ${AXE_PATH}`).toBe(true)
  await page.addScriptTag({ path: AXE_PATH })
  const violaciones = await page.evaluate(async ({ selector, reglas }) => {
    const axe = (globalThis as unknown as { axe: { run: (c: string, o: unknown) => Promise<{ violations: Violacion[] }> } }).axe
    const { violations } = await axe.run(selector, { runOnly: { type: 'rule', values: reglas } })
    return violations.flatMap((v) => v.nodes.map((n) => `${v.id} ${n.target.join(' ')} ${n.failureSummary ?? ''}`))
  }, { selector, reglas })
  expect(violaciones).toEqual([])
}

/** Alto y ancho del área táctil, contando el `::after` que amplía el objetivo sin cambiar el dibujo. */
function areaTactil(loc: Locator) {
  return loc.evaluate((el) => {
    const caja = el.getBoundingClientRect()
    const s = getComputedStyle(el, '::after')
    const despues = s.content !== 'none' && s.position === 'absolute'
    return {
      nombre: (el.getAttribute('aria-label') ?? el.textContent ?? '').trim(),
      alto: Math.round(Math.max(caja.height, despues ? Number.parseFloat(s.height) || 0 : 0)),
      ancho: Math.round(Math.max(caja.width, despues ? Number.parseFloat(s.width) || 0 : 0)),
    }
  })
}

async function exigir44(loc: Locator, minimo = 1) {
  const n = await loc.count()
  expect(n).toBeGreaterThanOrEqual(minimo)
  for (let i = 0; i < n; i += 1) {
    const a = await areaTactil(loc.nth(i))
    expect(a.alto, `alto de «${a.nombre}»`).toBeGreaterThanOrEqual(44)
    expect(a.ancho, `ancho de «${a.nombre}»`).toBeGreaterThanOrEqual(44)
  }
}

/** Contraste del texto con el primer fondo opaco hacia arriba (mezcla los fondos translúcidos). */
function contraste(loc: Locator) {
  return loc.evaluate((el) => {
    const lienzo = document.createElement('canvas').getContext('2d', { willReadFrequently: true })!
    const rgba = (css: string) => {
      lienzo.clearRect(0, 0, 1, 1)
      lienzo.fillStyle = css
      lienzo.fillRect(0, 0, 1, 1)
      const [r, g, b, a] = lienzo.getImageData(0, 0, 1, 1).data
      return [r, g, b, a / 255]
    }
    const capas: number[][] = []
    for (let n: Element | null = el; n; n = n.parentElement) {
      const c = rgba(getComputedStyle(n).backgroundColor)
      if (c[3] > 0) capas.push(c)
      if (c[3] === 1) break
    }
    let fondo = [255, 255, 255]
    for (const [r, g, b, a] of capas.reverse()) fondo = [r, g, b].map((v, i) => v * a + fondo[i] * (1 - a))
    const lum = (c: number[]) => {
      const [r, g, b] = c.map((v) => { const s = v / 255; return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4 })
      return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }
    const [a, b] = [lum(rgba(getComputedStyle(el).color).slice(0, 3)), lum(fondo)]
    return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05)
  })
}

const json = (data: unknown) => ({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })

const SIN_MOVIMIENTO = '*, *::before, *::after { transition: none !important; animation: none !important; } .hc-reveal, .hc-agregar { opacity: 1 !important; transform: none !important; }'

async function comunes(page: Page, tema: 'light' | 'dark' = 'light') {
  await page.addInitScript((theme) => {
    sessionStorage.setItem('hc-return-banner-dismissed', '1')
    localStorage.setItem('hc-promo-seen', String(Date.now()))
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
    localStorage.setItem('hc-mm-v1-welcome-seller-done', '1')
    localStorage.setItem('hotclick-ui', JSON.stringify({ state: { theme }, version: 0 }))
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
  }, tema)
}

const CATEGORIAS = ['Hogar', 'Regalos', 'Café'].map((nombre, i) => ({ id: i + 1, nombre, nombreCategoria: nombre, cantidad: 3, fotoUrl: null }))
const CATALOGO = Array.from({ length: 12 }, (_, i) => ({
  id: i + 1, nombreProducto: `Producto ${i + 1}`, precioVenta: 2500 + i * 900, stockActual: 5,
  categoria: { id: (i % 3) + 1, nombreCategoria: CATEGORIAS[i % 3].nombre }, empresaNombre: 'Tienda Luna', empresaSlug: 'tienda-luna',
}))

async function mockTienda(page: Page, empresa: Record<string, unknown>) {
  await page.route('**/api/**', (route) => {
    const path = new URL(route.request().url()).pathname
    if (!path.includes('/api/tienda/demo')) return route.fulfill(json([]))
    if (path.includes('/productos')) return route.fulfill(json({ content: [{ id: 1, nombre: 'Mouse', precio: 5000, stock: 4 }], totalPages: 1, totalElements: 1 }))
    if (path.includes('/categorias')) return route.fulfill(json([{ id: 1, nombreCategoria: 'Accesorios' }]))
    if (path.includes('/contenido')) return route.fulfill(json([]))
    return route.fulfill(json({ nombreComercial: 'Demo Store', ...empresa }))
  })
}

test.describe('N-043: objetivos táctiles de 44 px en móvil', () => {
  test.use({ viewport: { width: 360, height: 800 } })

  test('inicio: pestañas, chips, barra inferior y pie', async ({ page }) => {
    await comunes(page)
    await page.route('**/api/**', (route) => {
      const path = new URL(route.request().url()).pathname
      if (/\/productos$/.test(path)) return route.fulfill(json({ content: CATALOGO, totalElements: 12, totalPages: 1, number: 0, size: 50 }))
      if (path.includes('/categorias')) return route.fulfill(json(CATEGORIAS))
      return route.fulfill(json([]))
    })
    await page.goto('/?vista=productos', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('button', { name: 'Hogar' }).first()).toBeVisible()
    await exigir44(page.getByRole('navigation', { name: 'Vistas del inicio' }).or(page.locator('nav:has(a[aria-current="page"][href*="vista=productos"])')).first().getByRole('link'), 3)
    await exigir44(page.getByRole('group', { name: 'Filtro rápido' }).or(page.locator('[role="group"]:has(button[aria-pressed])')).first().getByRole('button'), 2)
    await exigir44(page.locator('nav.fixed.bottom-0 > :is(a, button)'), 5)
    await exigir44(page.locator('footer div div :is(a, button)'), 3)
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0)
  })

  test('checkout: cabecera, pie con el total y pie legal del checkout vacío', async ({ page }) => {
    await comunes(page)
    await page.route('**/api/**', (route) => route.fulfill(json([])))
    await page.goto('/checkout', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
    await exigir44(page.locator('nav.fixed.bottom-0 > :is(a, button)'), 5)
    await exigir44(page.locator('footer div div :is(a, button)'), 3)

    await page.evaluate(() => localStorage.setItem('hotclick-cart', JSON.stringify({
      state: { items: [{ id: 1, nombre: 'Mouse', precio: 5000, cantidad: 1, stock: 4 }], cartUpdatedAt: Date.now() }, version: 0,
    })))
    await page.goto('/checkout', { waitUntil: 'domcontentloaded' })
    await expect(page.getByLabel('Correo', { exact: true })).toBeVisible()
    await exigir44(page.getByRole('button', { name: 'Continuar a entrega' }))
    await exigir44(page.getByRole('button', { name: 'Volver' }))
  })
})

test.describe('N-050: contraste en tiendas con tema de marca', () => {
  test.use({ viewport: { width: 390, height: 844 } })

  for (const tema of ['light', 'dark'] as const) {
    for (const estiloTienda of ['tecnologia', 'cafe', 'panaderia', 'casa']) {
      test(`${estiloTienda} en ${tema}: chip activo y «+» legibles`, async ({ page }) => {
        await comunes(page, tema)
        await mockTienda(page, { estiloTienda })
        await page.goto('/tienda/demo', { waitUntil: 'domcontentloaded' })
        const chip = page.getByRole('button', { name: 'Todo', exact: true })
        await expect(chip).toBeVisible()
        await page.addStyleTag({ content: SIN_MOVIMIENTO })
        expect(await contraste(chip)).toBeGreaterThanOrEqual(4.5)
        await exigir44(chip)
        const agregar = page.getByRole('button', { name: 'Agregar al pedido: Mouse' })
        expect(await contraste(agregar)).toBeGreaterThanOrEqual(4.5)
        await agregar.click()
        expect(await contraste(page.getByRole('button', { name: 'Agregado al pedido: Mouse' }))).toBeGreaterThanOrEqual(4.5)
      })
    }
  }

  test('color primario y secundario claros: el texto pasa a oscuro', async ({ page }) => {
    await comunes(page)
    await mockTienda(page, { estiloTienda: 'moda', colorPrimario: '#7FD1FF', colorSecundario: '#FFE08A' })
    await page.goto('/tienda/demo', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: 'Agregar al pedido: Mouse' }).click()
    await page.addStyleTag({ content: SIN_MOVIMIENTO })
    expect(await contraste(page.getByRole('link', { name: /^Ver pedido/ }))).toBeGreaterThanOrEqual(4.5)
    expect(await contraste(page.getByRole('img', { name: 'Logo de Demo Store' }).locator('span'))).toBeGreaterThanOrEqual(4.5)
  })
})

function sesionVendedor() {
  const enc = (o: unknown) => Buffer.from(JSON.stringify(o)).toString('base64')
  return {
    state: {
      token: `${enc({ alg: 'none', typ: 'JWT' })}.${enc({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'EMPRENDEDOR' })}.x`,
      refreshToken: null, userId: 1, userEmail: 'vendedor@hotclick.test', userRole: 'EMPRENDEDOR', userName: 'Vendedor',
      empresaId: 1, empresaSlug: 'demo', empresaNombre: 'Demo', permissions: [], roles: ['EMPRENDEDOR'],
    },
    version: 0,
  }
}

test.describe('N-059: cuadre de caja', () => {
  for (const tema of ['light', 'dark'] as const) {
    test(`cada billete tiene nombre y los textos se leen (${tema})`, async ({ page }) => {
      await comunes(page, tema)
      await page.addInitScript((auth) => localStorage.setItem('hotclick-auth', JSON.stringify(auth)), sesionVendedor())
      await page.route('**/api/**', (route) => {
        const path = new URL(route.request().url()).pathname
        if (path.includes('/tenant/info')) return route.fulfill(json({ planNombre: 'NEGOCIO_PLUS', features: {}, estadoPlan: 'ACTIVO' }))
        if (path.includes('/pos/caja/activo')) {
          return route.fulfill(json({ id: 1, estado: 'ABIERTA', montoInicial: 10000, totalEfectivo: 5000, totalSinpe: 3000, totalTarjeta: 2000, totalTransferencia: 1000, numTransacciones: 4 }))
        }
        return route.fulfill(json([]))
      })
      await page.setViewportSize({ width: 1440, height: 1400 })
      await page.goto('/negocio-plus/pos', { waitUntil: 'domcontentloaded' })
      await page.getByRole('button', { name: 'Cerrar turno' }).click()
      await expect(page.getByRole('heading', { name: 'Cerrar turno' })).toBeVisible()
      await page.addStyleTag({ content: SIN_MOVIMIENTO })

      const dialogo = page.getByRole('dialog')
      await expect(dialogo.getByRole('spinbutton')).toHaveCount(9)
      await expect(dialogo.getByRole('spinbutton', { name: /^Cantidad de ₡/ })).toHaveCount(9)
      await page.getByRole('button', { name: 'Agregar uno de ₡20.000' }).click()
      await expect(page.getByRole('spinbutton', { name: 'Cantidad de ₡20.000' })).toHaveValue('1')
      await page.getByRole('spinbutton', { name: 'Cantidad de ₡100', exact: true }).fill('3')
      await expect(page.getByRole('textbox', { name: 'Notas del turno (opcional)' })).toBeVisible()

      const caja = page.getByRole('dialog')
      const textos = caja.locator('p, span, h2, label, button:not([disabled]), input')
      const total = await textos.count()
      expect(total).toBeGreaterThan(30)
      for (let i = 0; i < total; i += 1) {
        const el = textos.nth(i)
        const propio = await el.evaluate((n) => n instanceof HTMLInputElement || Array.from(n.childNodes).some((c) => c.nodeType === 3 && c.textContent?.trim()))
        if (propio) expect(await contraste(el), (await el.textContent()) || (await el.getAttribute('aria-label')) || '').toBeGreaterThanOrEqual(4.5)
      }
      await sinViolacionesAxe(page, '[role="dialog"]', ['label', 'color-contrast', 'button-name'])

      if (process.env.CAPTURAS_DIR) await page.screenshot({ path: `${process.env.CAPTURAS_DIR}/cuadre-${tema}.png` })
    })
  }
})
