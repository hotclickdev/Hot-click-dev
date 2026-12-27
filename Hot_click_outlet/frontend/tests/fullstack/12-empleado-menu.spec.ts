import { test, expect, type Page } from '@playwright/test'
import { QA, auth, login, loginUi, miembro } from './api'

/**
 * Modelo Dueño + Empleado (PR 6/6). Un Empleado (EDITOR) recorre todo su menú del panel PyME sin ningún 403 en la
 * red y sin ver pantallas del dueño; las URL del dueño escritas a mano lo devuelven al inicio. El dueño ve lo mismo
 * que antes, y el de Negocio Plus tiene Equipo y Sucursales (H-76).
 */
const SOLO_DUENO = [/^tu plan$/i, /^mi dinero$/i, /^mi dinero y plan$/i, /^equipo$/i, /^mi equipo$/i, /^datos de tu negocio$/i, /^reportes$/i]

function vigilar403(page: Page): string[] {
  const prohibidas: string[] = []
  page.on('response', (r) => {
    if (r.status() === 403 && r.url().includes('/api/')) {
      prohibidas.push(`${r.request().method()} ${new URL(r.url()).pathname}`)
    }
  })
  return prohibidas
}

/** `/pyme/pos`, `/negocio-plus/pos`…: la caja vive fuera del layout con menú lateral. */
function esCaja(href: string): boolean {
  return /\/pos\/?$/.test(new URL(href, 'http://x').pathname)
}

async function hrefsDelMenu(page: Page): Promise<string[]> {
  const nav = page.getByRole('navigation', { name: 'Navegación vendedor' })
  await expect(nav).toBeVisible({ timeout: 15_000 })
  const hrefs = await nav.getByRole('link').evaluateAll((els) => els.map((e) => e.getAttribute('href') ?? ''))
  return hrefs.filter(Boolean)
}

test.describe.serial('Equipo — Empleado sin 403 y sin pantallas del dueño', () => {
  let empleado: { correo: string; contrasena: string }

  test.beforeAll(async ({ request }) => {
    empleado = await miembro(request, auth(await login(request, QA.PYME)), 'EDITOR')
  })

  test('Empleado: recorre todo su menú sin ningún 403', async ({ page }) => {
    // Recorre ~10 pantallas; algunas sondean la API y nunca llegan a «networkidle».
    test.setTimeout(180_000)
    await page.setViewportSize({ width: 1280, height: 900 })
    const prohibidas = vigilar403(page)
    const r = await loginUi(page, empleado.correo, empleado.contrasena)
    const cuerpo = (await r.json()) as { capacidades?: string[] }
    expect(cuerpo.capacidades).toEqual(expect.arrayContaining(['pos', 'pedidos', 'productos']))
    expect(cuerpo.capacidades).not.toEqual(expect.arrayContaining(['plan']))

    await page.goto('/pyme')
    const hrefs = await hrefsDelMenu(page)
    const nav = page.getByRole('navigation', { name: 'Navegación vendedor' })
    for (const nombre of SOLO_DUENO) await expect(nav.getByRole('link', { name: nombre })).toHaveCount(0)

    for (const href of hrefs) {
      await page.goto(href)
      if (esCaja(href)) {
        // «Caja (POS)» se monta a pantalla completa (`rutasCajaRelativas` → `POSShell`, fuera de `SellerShell`):
        // no tiene menú lateral. Basta con que el Empleado se quede en la caja (sin volver al inicio ni a /login).
        await expect(page).toHaveURL(new RegExp(`${href}(/|\\?|$)`), { timeout: 15_000 })
        await expect(page.locator('.hc-seller-theme').first()).toBeVisible({ timeout: 15_000 })
      } else {
        await expect(nav).toBeVisible({ timeout: 15_000 })
      }
      // Tope por pantalla: da tiempo a que salgan sus llamadas sin colgarse en las que sondean.
      await page.waitForLoadState('networkidle', { timeout: 8_000 }).catch(() => undefined)
    }
    await page.goto('/pyme/opciones')
    await expect(page.getByText(/^ayuda y soporte$/i).first()).toBeVisible({ timeout: 15_000 })
    for (const nombre of [/^tu plan$/i, /^mi dinero$/i, /^mi dinero y plan$/i, /^datos de tu negocio$/i]) {
      await expect(page.getByText(nombre)).toHaveCount(0)
    }
    await page.waitForLoadState('networkidle', { timeout: 8_000 }).catch(() => undefined)
    expect(prohibidas, prohibidas.join('\n')).toEqual([])
  })

  test('Empleado: URL del dueño escrita a mano vuelve al inicio del panel', async ({ page }) => {
    await loginUi(page, empleado.correo, empleado.contrasena)
    for (const ruta of ['/pyme/plan', '/pyme/cobro', '/pyme/equipo', '/pyme/negocio']) {
      await page.goto(ruta)
      await expect(page).toHaveURL(/\/pyme\/?$/, { timeout: 15_000 })
    }
  })

  test('Dueño PyME: ve Equipo y Mi dinero y plan en el menú lateral', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await loginUi(page, QA.PYME)
    await page.goto('/pyme')
    await hrefsDelMenu(page)
    const nav = page.getByRole('navigation', { name: 'Navegación vendedor' })
    await expect(nav.getByRole('link', { name: /^equipo$/i })).toBeVisible()
    await expect(nav.getByRole('link', { name: /^mi dinero y plan$/i })).toBeVisible()
  })

  test('Dueño Negocio Plus: Equipo y Sucursales; /negocio-plus/equipo no queda en blanco (H-76)', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 })
    await loginUi(page, QA.NEGOCIO_PLUS)
    await page.goto('/negocio-plus')
    await hrefsDelMenu(page)
    const nav = page.getByRole('navigation', { name: 'Navegación vendedor' })
    await expect(nav.getByRole('link', { name: /^equipo$/i })).toBeVisible()
    await expect(nav.getByRole('link', { name: /^sucursales$/i })).toBeVisible()
    await page.goto('/negocio-plus/equipo')
    await expect(page.getByRole('heading').first()).toBeVisible({ timeout: 15_000 })
    await expect(page).toHaveURL(/\/negocio-plus\/equipo/)
  })
})
