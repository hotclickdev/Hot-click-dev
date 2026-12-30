/**
 * Aceptar la invitación a «Mi equipo» desde el enlace del correo. API simulada con el sobre real
 * (`ResponseDTO`: success, message, data) que devuelve InvitacionEquipoController.
 * Run: pnpm exec playwright test tests/equipo-invitacion.spec.ts
 */
import { test, expect, type Page } from '@playwright/test'
import { payloadAuth } from './seller-wizard-helpers'

test.use(process.env.CI ? {} : { channel: 'chrome' })

const CODIGO_INVITACION = 'invitacion-de-prueba'
const CORREO = 'invitada@hotclick.test'

async function preparar(page: Page, cuentaExiste: boolean, sesionCorreo?: string) {
  const envios: Array<{ ruta: string; cuerpo: unknown }> = []
  await page.route('**/api/**', async (route) => {
    const ruta = new URL(route.request().url()).pathname
    if (ruta.includes('equipo-invitacion')) envios.push({ ruta, cuerpo: route.request().postDataJSON() })
    const data = ruta.endsWith('/equipo-invitacion/consultar')
      ? { negocio: 'Taller Sol', rolEnEmpresa: 'EDITOR', correo: CORREO, cuentaExiste }
      : ruta.includes('aceptar') ? null : []
    await route.fulfill({ json: { success: true, message: 'Invitación', data } })
  })
  const auth = payloadAuth()
  await page.addInitScript((sesion) => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    if (sesion) localStorage.setItem('hotclick-auth', JSON.stringify(sesion))
  }, sesionCorreo ? { ...auth, state: { ...auth.state, userEmail: sesionCorreo } } : null)
  await page.goto(`/equipo/invitacion#t=${CODIGO_INVITACION}`, { waitUntil: 'domcontentloaded' })
  return envios
}

test('cuenta nueva: ve el negocio, define la contraseña y queda en el equipo', async ({ page }) => {
  const envios = await preparar(page, false)
  await expect(page.getByText('Taller Sol')).toBeVisible()
  await expect(page.getByText(CORREO)).toBeVisible()
  const contrasena = 'Prueba-Segura-2026'
  await page.getByLabel('Elegí tu contraseña').fill(contrasena)
  await page.getByLabel('Repetí la contraseña').fill(contrasena)
  await page.getByRole('button', { name: 'Definir contraseña y aceptar' }).click()
  await expect(page.getByText('Listo: ya sos parte del equipo.')).toBeVisible()
  expect(envios.at(-1)).toEqual({
    ruta: '/api/auth/equipo-invitacion/aceptar-cuenta-nueva', cuerpo: { token: CODIGO_INVITACION, contrasena },
  })
})

test('cuenta existente con su sesión abierta: acepta con un botón', async ({ page }) => {
  const envios = await preparar(page, true, CORREO)
  await page.getByRole('button', { name: 'Aceptar invitación' }).click()
  await expect(page.getByText('Listo: ya sos parte del equipo.')).toBeVisible()
  expect(envios.at(-1)).toEqual({ ruta: '/api/equipo-invitaciones/aceptar', cuerpo: { token: CODIGO_INVITACION } })
})

test('cuenta existente sin sesión: la manda a iniciar sesión', async ({ page }) => {
  await preparar(page, true)
  await expect(page.getByText('Para aceptar, iniciá sesión con tu cuenta de')).toBeVisible()
  await expect(page.locator('main').getByRole('button', { name: 'Iniciar sesión' })).toBeVisible()
})
