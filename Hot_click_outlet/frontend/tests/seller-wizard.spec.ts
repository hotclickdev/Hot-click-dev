/**
 * Smoke checklist PYME + Negocio Plus (local Playwright):
 * - Ambos: /productos/nuevo (Paso 1/5), /bodegas/nueva, /plan (1/3),
 *   /cobro/nuevo, /negocio, /perfil
 * - Solo PYME: /pyme/equipo → Invitar miembro (wizard)
 * - Solo Plus: /negocio-plus/sucursales → Agregar sucursal (Paso 1/3)
 * Run: pnpm exec playwright test tests/seller-wizard.spec.ts
 */
import { test, expect } from '@playwright/test'
import {
  entrarSeller,
  expectPaso,
  prefijoPorPlan,
} from './seller-wizard-helpers'

test.use(process.env.CI ? {} : { channel: 'chrome' })

test.describe('Wizard conversacional PYME', () => {
  test('agregar producto: ve Paso 1 de 5', async ({ page }) => {
    await entrarSeller(page, 'PYME')
    await expectPaso(page, '/pyme/productos/nuevo', 'Paso 1 de 5', 'Tipo de producto')
  })

  test('nueva bodega: ve progreso Paso 1 de 4', async ({ page }) => {
    await entrarSeller(page, 'PYME')
    await expectPaso(page, '/pyme/bodegas/nueva', 'Paso 1 de 4', 'Nombre de la bodega')
  })

  test('comparar planes: ve Paso 1 de 3', async ({ page }) => {
    await entrarSeller(page, 'PYME', { billingPlanes: true })
    await expectPaso(page, '/pyme/plan', 'Paso 1 de 3', 'Elegí tu plan', 20_000)
    await expect(page.getByRole('button', { name: 'Mejorar a Negocio Plus' })).toBeVisible()
  })

  test('cobro/nuevo: ve Paso 1 de 2', async ({ page }) => {
    await entrarSeller(page, 'PYME')
    await expectPaso(page, '/pyme/cobro/nuevo', 'Paso 1 de 2', 'Datos de la cuenta')
    await expect(page.getByRole('button', { name: 'Continuar' })).toBeVisible()
  })

  test('negocio (Tienda): ve Paso 1 de 4', async ({ page }) => {
    await entrarSeller(page, 'PYME')
    await expectPaso(page, '/pyme/apariencia?tab=negocio', 'Paso 1 de 4', 'Identidad del negocio', 20_000)
    await expect(page.getByRole('button', { name: 'Continuar' })).toBeVisible()
  })

  test('perfil (ruta vieja → Tienda): ve Paso 1 de 4', async ({ page }) => {
    await entrarSeller(page, 'PYME')
    await expectPaso(page, '/pyme/perfil', 'Paso 1 de 4', 'Identidad del negocio', 20_000)
    await expect(page.getByRole('button', { name: 'Continuar' })).toBeVisible()
  })

  test('equipo: invite form wizard Paso 1 de 4', async ({ page }) => {
    await entrarSeller(page, 'PYME')
    await page.goto('/pyme/equipo', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: 'Mi Equipo' })).toBeVisible({ timeout: 20_000 })
    await page.getByRole('button', { name: '+ Invitar miembro' }).click()
    await expect(page.getByText('Paso 1 de 4')).toBeVisible()
    await expect(page.getByRole('heading', { name: '¿Cómo se llama?' })).toBeVisible()
    await expect(page.getByRole('button', { name: 'Continuar' })).toBeVisible()
  })

  test('PlanPathGate redirige /emprendedor → /pyme según tenant', async ({ page }) => {
    await entrarSeller(page, 'PYME')
    await page.goto('/emprendedor/productos/nuevo', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/pyme\/productos\/nuevo/)
    await expect(page.getByText('Paso 1 de 5')).toBeVisible()
  })
})

test.describe('Wizard conversacional Negocio Plus', () => {
  test('agregar producto: ve Paso 1 de 5', async ({ page }) => {
    const base = prefijoPorPlan('NEGOCIO_PLUS')
    await entrarSeller(page, 'NEGOCIO_PLUS')
    await expectPaso(page, `${base}/productos/nuevo`, 'Paso 1 de 5', 'Tipo de producto')
  })

  test('nueva bodega: ve Paso 1 de 4', async ({ page }) => {
    const base = prefijoPorPlan('NEGOCIO_PLUS')
    await entrarSeller(page, 'NEGOCIO_PLUS')
    await expectPaso(page, `${base}/bodegas/nueva`, 'Paso 1 de 4', 'Nombre de la bodega')
  })

  test('comparar planes: ve Paso 1 de 3', async ({ page }) => {
    const base = prefijoPorPlan('NEGOCIO_PLUS')
    await entrarSeller(page, 'NEGOCIO_PLUS', { billingPlanes: true })
    await expectPaso(page, `${base}/plan`, 'Paso 1 de 3', 'Elegí tu plan', 20_000)
  })

  test('cobro/nuevo: ve Paso 1 de 2', async ({ page }) => {
    const base = prefijoPorPlan('NEGOCIO_PLUS')
    await entrarSeller(page, 'NEGOCIO_PLUS')
    await expectPaso(page, `${base}/cobro/nuevo`, 'Paso 1 de 2', 'Datos de la cuenta')
    await expect(page.getByRole('button', { name: 'Continuar' })).toBeVisible()
  })

  test('negocio (Tienda): ve Paso 1 de 4', async ({ page }) => {
    const base = prefijoPorPlan('NEGOCIO_PLUS')
    await entrarSeller(page, 'NEGOCIO_PLUS')
    await expectPaso(page, `${base}/apariencia?tab=negocio`, 'Paso 1 de 4', 'Identidad del negocio', 20_000)
  })

  test('perfil (ruta vieja → Tienda): ve Paso 1 de 4', async ({ page }) => {
    const base = prefijoPorPlan('NEGOCIO_PLUS')
    await entrarSeller(page, 'NEGOCIO_PLUS')
    await expectPaso(page, `${base}/perfil`, 'Paso 1 de 4', 'Identidad del negocio', 20_000)
  })

  test('sucursales: create wizard Paso 1 de 3', async ({ page }) => {
    await entrarSeller(page, 'NEGOCIO_PLUS')
    await page.goto('/negocio-plus/sucursales', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: 'Mis Sucursales' })).toBeVisible({ timeout: 20_000 })
    await page.getByRole('button', { name: '+ Agregar sucursal' }).click()
    const dialog = page.getByRole('dialog')
    await expect(dialog).toBeVisible()
    await expect(dialog.getByText('Paso 1 de 3')).toBeVisible()
    await expect(dialog.getByRole('heading', { name: 'Nombre de la sucursal' })).toBeVisible()
    await expect(dialog.getByRole('button', { name: 'Continuar' })).toBeVisible()
  })
})

test.describe('Aviso «Primero creá tu bodega»', () => {
  test('PYME sin bodegas: el alta de producto muestra el aviso con botón a la bodega', async ({ page }) => {
    await entrarSeller(page, 'PYME', { sinBodegas: true })
    await page.goto('/pyme/productos/nuevo', { waitUntil: 'domcontentloaded' })
    const aviso = page.getByTestId('aviso-sin-bodega')
    await expect(aviso).toBeVisible({ timeout: 15_000 })
    await expect(aviso).toContainText('Primero creá tu bodega')
    await expect(page.getByText('Paso 1 de 5')).toHaveCount(0)
    await aviso.getByRole('link').click()
    await expect(page).toHaveURL(/\/pyme\/bodegas\/nueva/)
  })
})
