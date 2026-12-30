import { test, expect } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

test('devoluciones explica el proceso sin emojis', async ({ page }) => {
  await page.route('**/api/**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: [] }),
    })
  })
  await page.setViewportSize({ width: 1280, height: 800 })
  await page.goto('/devoluciones', { waitUntil: 'domcontentloaded' })

  await expect(page.getByText('8 días hábiles').first()).toBeVisible()
  // Política del 19 dic 2026: el proceso vive en «Garantía» (cuatro pasos) y «Reembolsos», no en una sección aparte.
  await expect(page.getByRole('heading', { name: 'Garantía', exact: true })).toBeVisible()
  for (const paso of ['Paso 1 — Reclamo:', 'Paso 2 — Respuesta:', 'Paso 3 — Diagnóstico:', 'Paso 4 — Solución:']) {
    await expect(page.getByText(paso)).toBeVisible()
  }
  await expect(page.getByRole('heading', { name: 'Reembolsos', exact: true })).toBeVisible()
  await expect(page.getByText('📦')).toHaveCount(0)
  await expect(page.getByText('💬')).toHaveCount(0)
  await expect(page.getByText('💳')).toHaveCount(0)
})
