/**
 * El negocio Emprendedor ve en su panel el aviso de la mensualidad y, si ya debe pagar, el acceso a su plan.
 * API simulada. Run: pnpm exec playwright test tests/emprendedor-mensualidad.spec.ts
 */
import { test, expect, type Page } from '@playwright/test'
import { entrarSeller, payloadAuth } from './seller-wizard-helpers'

test.use(process.env.CI ? {} : { channel: 'chrome' })

const RUTAS = ['', '/productos', '/pedidos', '/reportes', '/opciones', '/dinero-y-plan?tab=plan']
const PREVIO = { montoCrc: 5000, moneda: 'CRC', cobroDesde: '2099-02-01', yaCobra: false, diasGratisRestantes: 9 }

/** GET /billing/suscripcion responde el mapa plano, sin ResponseDTO. */
async function preparar(page: Page, mensual: object | null, estadoPlan = 'ACTIVO') {
  let consultas = 0
  await entrarSeller(page, 'EMPRENDEDOR')
  await page.route('**/api/tenant/info', (route) => route.fulfill({
    json: { success: true, data: { planNombre: 'EMPRENDEDOR', estadoPlan, features: {} } },
  }))
  await page.route('**/api/billing/suscripcion', (route) => {
    consultas += 1
    return route.fulfill({ json: { estado: 'SIN_SUSCRIPCION', ...(mensual ? { emprendedorMensual: mensual } : {}) } })
  })
  return () => consultas
}

test('el aviso con monto y fecha sale en todas las pantallas del panel', async ({ page }) => {
  await preparar(page, PREVIO)
  for (const ruta of RUTAS) {
    await page.goto(`/emprendedor${ruta}`, { waitUntil: 'domcontentloaded' })
    const aviso = page.getByTestId('aviso-mensualidad-emprendedor')
    await expect(aviso, ruta).toBeVisible()
    await expect(aviso).toContainText(/5\D?000/)
    await expect(aviso).toContainText('2099')
    await expect(aviso).toContainText('9 días')
  }
})

test('con el pago exigido muestra el aviso y lleva a la pestaña Plan de Mi dinero y plan', async ({ page }) => {
  await preparar(page, { ...PREVIO, cobroDesde: '2026-01-01', yaCobra: true, diasGratisRestantes: 0 }, 'REQUIERE_MEMBRESIA')
  await page.goto('/emprendedor', { waitUntil: 'domcontentloaded' })
  await expect(page.getByTestId('aviso-mensualidad-emprendedor')).toContainText(/5\D?000/)
  await expect(page.getByText('Activa tu membresía para vender')).toBeVisible()
  await page.getByRole('button', { name: 'Ver tu plan' }).click()
  await expect(page).toHaveURL(/\/emprendedor\/dinero-y-plan\?tab=plan$/)
})

test('con la mensualidad apagada no aparece nada', async ({ page }) => {
  const consultas = await preparar(page, null)
  await page.goto('/emprendedor', { waitUntil: 'domcontentloaded' })
  await expect.poll(consultas).toBeGreaterThan(0)
  await expect(page.getByTestId('aviso-mensualidad-emprendedor')).toHaveCount(0)
  await expect(page.getByText('Activa tu membresía para vender')).toHaveCount(0)
})

test('el empleado no ve el cobro ni lo consulta', async ({ page }) => {
  const consultas = await preparar(page, PREVIO, 'REQUIERE_MEMBRESIA')
  const auth = payloadAuth()
  await page.addInitScript((sesion) => localStorage.setItem('hotclick-auth', JSON.stringify(sesion)),
    { ...auth, state: { ...auth.state, rolEquipo: 'EDITOR' } })
  await page.goto('/emprendedor', { waitUntil: 'networkidle' })
  await expect(page.locator('main').first()).toBeVisible()
  await expect(page.getByTestId('aviso-mensualidad-emprendedor')).toHaveCount(0)
  await expect(page.getByText('Activa tu membresía para vender')).toHaveCount(0)
  expect(consultas()).toBe(0)
})
