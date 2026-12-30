/**
 * Admin → Revisar → Imágenes muestra la cola que devuelve AdminImagenModeracionController (dentro de ResponseDTO).
 * API simulada. Run: pnpm exec playwright test tests/plataforma-imagenes.spec.ts
 */
import { test, expect } from '@playwright/test'
import { jwtSinFirmar } from './seller-wizard-helpers'

test.use(process.env.CI ? {} : { channel: 'chrome' })

const foto = (id: number, motivo: string) => ({
  id, origen: 'PRODUCTO', estado: 'PENDIENTE_REVISION', motivo, modo: 'activo', empresaId: 7,
  enCuarentena: true, urlPublica: null, puntajes: null, creadoEn: '2026-12-20T10:00:00',
})

test('la cola de imágenes muestra las fotos por revisar', async ({ page }) => {
  const cola = { modo: 'activo', conteos: { PENDIENTE_REVISION: 2 }, total: 2, items: [foto(1, 'Posible arma'), foto(2, 'Texto dudoso')] }
  await page.route('**/api/**', (route) => {
    const ruta = new URL(route.request().url()).pathname
    return route.fulfill({ json: { success: true, message: 'Imágenes', data: ruta === '/api/admin/imagenes' ? cola : [] } })
  })
  await page.addInitScript((sesion) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(sesion))
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
  }, {
    state: {
      token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'ADMIN' }),
      refreshToken: null, userId: 1, userEmail: 'admin@hotclick.test', userRole: 'ADMIN', userName: 'ADMIN',
      empresaId: null, permissions: [], roles: ['ADMIN'],
    },
    version: 0,
  })
  await page.goto('/plataforma/moderacion/imagenes', { waitUntil: 'domcontentloaded' })
  await expect(page.getByRole('heading', { name: 'Posible arma' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Texto dudoso' })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Aprobar' })).toHaveCount(2)
})
