/**
 * El dueño de un plan Emprendedor encuentra «Mi equipo» en Opciones y gestiona miembros e invitaciones.
 * API simulada: no toca el backend. Run: pnpm exec playwright test tests/equipo-emprendedor.spec.ts
 */
import { test, expect, type Page } from '@playwright/test'
import { entrarSeller } from './seller-wizard-helpers'

test.use(process.env.CI ? {} : { channel: 'chrome' })

const DUENO = { id: 1, nombre: 'Duena Prueba', correo: 'duena@hotclick.test', rolEnEmpresa: 'PROPIETARIO', estado: 1 }
const INVITACION = {
  id: 7,
  nombre: 'Persona Invitada',
  correo: 'invitada@hotclick.test',
  rolEnEmpresa: 'EDITOR',
  venceEn: '2099-01-15T12:00:00',
}

/** Estado en memoria: cancelar la invitación la saca de la siguiente lectura, como en el servidor. */
async function simularEquipo(page: Page, invitaciones: Array<typeof INVITACION>) {
  const llamadas: string[] = []
  let pendientes = invitaciones
  await page.route('**/api/tenant/info', (route) => route.fulfill({
    json: { success: true, data: { planNombre: 'EMPRENDEDOR', features: {}, maxUsuarios: 2 } },
  }))
  await page.route('**/api/empresa/equipo**', (route) => route.fulfill({ json: { success: true, data: [DUENO] } }))
  await page.route('**/api/empresa/equipo/invitaciones**', async (route) => {
    const metodo = route.request().method()
    const ruta = new URL(route.request().url()).pathname
    if (metodo !== 'GET') llamadas.push(`${metodo} ${ruta}`)
    if (metodo === 'DELETE') pendientes = []
    await route.fulfill({ json: { success: true, data: pendientes } })
  })
  await page.route('**/api/empresa/equipo/invitaciones/*/reenviar', async (route) => {
    llamadas.push(`${route.request().method()} ${new URL(route.request().url()).pathname}`)
    await route.fulfill({ json: { success: true, data: null } })
  })
  return llamadas
}

test('llega a Mi equipo desde Opciones y abre el formulario de invitar', async ({ page }) => {
  await entrarSeller(page, 'EMPRENDEDOR')
  await simularEquipo(page, [])
  await page.goto('/emprendedor/opciones', { waitUntil: 'domcontentloaded' })
  await page.locator('main a[href="/emprendedor/opciones/equipo"]').click()
  await expect(page.getByRole('heading', { name: 'Mi Equipo' })).toBeVisible()
  await expect(page.getByText('Usás 1 de 2 lugares de tu plan.')).toBeVisible()
  await page.getByRole('button', { name: '+ Invitar miembro' }).click()
  await expect(page.getByText('Paso 1 de 4')).toBeVisible()
})

test('si el servidor solo manda nombre y rol, la pantalla es de lectura y no muestra error', async ({ page }) => {
  await entrarSeller(page, 'EMPRENDEDOR')
  await page.route('**/api/empresa/equipo**', (route) => route.fulfill({
    json: { success: true, data: [{ nombre: 'Persona Companera', rolEnEmpresa: 'EDITOR' }] },
  }))
  await page.route('**/api/empresa/equipo/invitaciones**', (route) => route.fulfill({
    status: 403, json: { success: false, message: 'Sin permiso' },
  }))
  await page.goto('/emprendedor/opciones/equipo', { waitUntil: 'domcontentloaded' })
  await expect(page.getByText('Persona Companera')).toBeVisible()
  await expect(page.getByRole('button', { name: '+ Invitar miembro' })).toHaveCount(0)
  await expect(page.locator('main').getByRole('alert')).toHaveCount(0)
})

test('con el cupo lleno no deja invitar; reenvía y cancela la invitación pendiente', async ({ page }) => {
  await entrarSeller(page, 'EMPRENDEDOR')
  const llamadas = await simularEquipo(page, [INVITACION])
  await page.goto('/emprendedor/opciones/equipo', { waitUntil: 'domcontentloaded' })
  const invitar = page.getByRole('button', { name: '+ Invitar miembro' })
  await expect(page.getByText('Ya usás los 2 lugares de tu plan.')).toBeVisible()
  await expect(invitar).toBeDisabled()

  await page.getByRole('button', { name: 'Reenviar la invitación a Persona Invitada' }).click()
  await expect(page.getByText('Invitación reenviada a Persona Invitada.')).toBeVisible()

  await page.getByRole('button', { name: 'Cancelar invitación de Persona Invitada' }).click()
  await page.getByRole('button', { name: 'Sí, cancelar la invitación' }).click()
  await expect(page.getByText('Todavía no hay empleados')).toBeVisible()
  await expect(invitar).toBeEnabled()
  expect(llamadas).toEqual([
    'POST /api/empresa/equipo/invitaciones/7/reenviar',
    'DELETE /api/empresa/equipo/invitaciones/7',
  ])
})
