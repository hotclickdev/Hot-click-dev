import { test, expect, type Page, type Route } from '@playwright/test'
import { cuerpoMarca, validarMarca } from '../src/pages/admin/configuracion/sistemaMarcaHelpers.ts'
import { VENDEDOR_WA_FAKE } from './helpers/soporteFake'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

const PERFIL = {
  id: 1,
  estadoEmpresa: 'ACTIVO',
  visibilidadPublica: true,
  slug: 'demo',
  nombreEmpresa: 'Demo',
  nombreComercial: 'Café de Ana',
  tagline: 'Tostado en Pérez Zeledón',
  numeroWhatsapp: '50600000004',
  colorPrimario: '#E73B33',
  colorSecundario: '#152B5E',
  colorAcento: '#1747A8',
  logoUrl: '',
  footerTexto: '',
}

async function sesionDueño(page: Page, onPut?: (body: Record<string, unknown>) => void) {
  await page.route('**/api/**', async (route: Route) => {
    const req = route.request()
    const path = new URL(req.url()).pathname
    const json = (data: unknown) => route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data }),
    })
    if (req.method() === 'PUT' && path.endsWith('/empresa/perfil')) {
      const body = req.postDataJSON() as Record<string, unknown>
      onPut?.(body)
      return json({ ...PERFIL, ...body })
    }
    if (path.includes('/empresa/perfil')) return json(PERFIL)
    return json([])
  })
  await page.addInitScript((auth: { state: Record<string, unknown>; version: number }) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hotclick-setup-dismissed', '1')
    // Sin esto el modal «Bienvenido… Empezar guías» del asistente tapa el botón Continuar.
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
      analytics: false,
      functional: true,
      timestamp: Date.now(),
    }))
  }, {
    state: {
      token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'EMPRENDEDOR' }),
      refreshToken: null,
      userId: 1,
      userEmail: 'dueno@hotclick.test',
      userRole: 'EMPRENDEDOR',
      userName: 'Dueño',
      empresaId: 1,
      empresaSlug: 'demo',
      empresaNombre: 'Demo',
      permissions: [],
      roles: ['EMPRENDEDOR'],
    },
    version: 0,
  })
}

test.describe('Sistema — marca de la tienda', () => {
  test('el dueño edita nombre y WhatsApp del perfil, no un localStorage de HotClick', async ({ page }) => {
    const puts: Record<string, unknown>[] = []
    await sesionDueño(page, (body) => puts.push(body))
    await page.setViewportSize({ width: 1280, height: 800 })
    await page.goto('/admin/configuracion?seccion=marca', { waitUntil: 'domcontentloaded' })

    // df3127371 / b9459e37e: el formulario de marca de Sistema se retiró; la ruta vieja lleva
    // al asistente «Datos de tu Negocio» del vendedor, que guarda en PUT /empresa/perfil.
    await expect(page).toHaveURL(/\/emprendedor\/apariencia\?tab=negocio/)
    const nombre = page.getByLabel('Nombre del negocio')
    await expect(nombre).toHaveValue('Café de Ana')
    await expect(nombre).not.toHaveValue('HotClick')
    await expect(page.getByText('Tu tienda de electrónica y tecnología en Costa Rica')).toHaveCount(0)

    await nombre.fill('Café de Ana y Juan')
    await page.getByRole('button', { name: 'Continuar' }).click()
    const whatsapp = page.getByLabel('WhatsApp de contacto')
    await expect(whatsapp).toHaveValue('50600000004')
    // El campo guarda solo los 8 dígitos de CR (quita el prefijo 506).
    await whatsapp.fill(VENDEDOR_WA_FAKE)
    await page.getByRole('button', { name: 'Continuar' }).click()
    // En «Tienda» hay un cuarto paso: «Tú (responsable)».
    await page.getByRole('button', { name: 'Continuar' }).click()
    await page.getByRole('button', { name: 'Guardar datos' }).click()

    await expect.poll(() => puts.length).toBe(1)
    expect(puts[0].nombreComercial).toBe('Café de Ana y Juan')
    expect(puts[0].numeroWhatsapp).toBe(VENDEDOR_WA_FAKE.slice(3))
  })
})

test('la marca de Sistema no usa localStorage ni el formulario de Admin IT', () => {
  expect(validarMarca({
    nombreComercial: '',
    tagline: '',
    numeroWhatsapp: '',
    colorPrimario: '#E73B33',
    colorSecundario: '#152B5E',
    colorAcento: '#1747A8',
    logoUrl: '',
    footerTexto: '',
  }).nombreComercial).toBeTruthy()
  const cuerpo = cuerpoMarca({
    nombreComercial: '  Café  ',
    tagline: 'Hola',
    numeroWhatsapp: '5068',
    colorPrimario: '#E73B33',
    colorSecundario: '#152B5E',
    colorAcento: '#0EA5E9',
    logoUrl: '',
    footerTexto: ' Pie ',
  })
  expect(cuerpo.nombreComercial).toBe('Café')
  expect(cuerpo.colorAcento).toBe('#0EA5E9')
})
