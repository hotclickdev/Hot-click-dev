/**
 * Alta de bodega en una pantalla: «Usar mi ubicación», mapa (Leaflet + OpenStreetMap) y dirección del punto, en 390 px.
 * Run: pnpm exec playwright test tests/mapa-bodega.spec.ts
 */
import { test, expect, type Page, type Route } from '@playwright/test'
import { entrarSeller } from './seller-wizard-helpers'

test.use(process.env.CI ? {} : { channel: 'chrome' })
test.use({ viewport: { width: 390, height: 844 } })

const ESCAZU = { state: 'Provincia San José', county: 'Cantón Escazú', suburb: 'San Rafael' }
const BELEN = { state: 'Provincia Heredia', county: 'Cantón Belén', suburb: 'San Antonio' }

function json(route: Route, cuerpo: unknown, status = 200) {
  return route.fulfill({
    status,
    contentType: 'application/json',
    headers: { 'access-control-allow-origin': '*' },
    body: JSON.stringify(cuerpo),
  })
}

type Opciones = { direcciones?: Record<string, string>[]; estadoDireccion?: number }

/** Abre el alta con las teselas y Nominatim simulados. Devuelve cuántas direcciones se consultaron. */
async function abrirAlta(page: Page, { direcciones = [ESCAZU], estadoDireccion = 200 }: Opciones = {}) {
  let consultas = 0
  await page.route('https://tile.openstreetmap.org/**', (route) => route.abort())
  await page.route('https://nominatim.openstreetmap.org/**', (route) => {
    const address = direcciones[Math.min(consultas, direcciones.length - 1)]
    consultas += 1
    return json(route, { address: { country_code: 'cr', ...address } }, estadoDireccion)
  })
  await entrarSeller(page, 'PYME', { sinBodegas: true })
  await page.route('**/api/division-territorial', (route) => json(route, {
    success: true,
    data: [
      { nombre: 'San José', cantones: [{ nombre: 'Escazú', distritos: ['San Antonio', 'San Rafael'] }] },
      { nombre: 'Heredia', cantones: [{ nombre: 'Belén', distritos: ['San Antonio', 'La Ribera'] }] },
    ],
  }))
  await page.goto('/pyme/bodegas/nueva')
  await expect(page.getByTestId('mapa-bodega')).toBeVisible({ timeout: 20_000 })
  return { consultas: () => consultas }
}

async function permitirUbicacion(page: Page) {
  await page.context().grantPermissions(['geolocation'])
  await page.context().setGeolocation({ latitude: 9.9189, longitude: -84.1399 })
}

async function tocarMapa(page: Page, dx = 0) {
  const mapa = page.getByTestId('mapa-bodega')
  const caja = await mapa.boundingBox()
  await mapa.click({ position: { x: caja!.width / 2 + dx, y: caja!.height / 2 } })
}

async function esperarDivision(page: Page, provincia: string, canton: string, distrito: string) {
  await expect(page.getByRole('combobox', { name: /^Provincia/ })).toHaveValue(provincia)
  await expect(page.getByRole('combobox', { name: /^Cantón/ })).toHaveValue(canton)
  await expect(page.getByRole('combobox', { name: /^Distrito/ })).toHaveValue(distrito)
}

const usarUbicacion = (page: Page) => page.getByRole('button', { name: 'Usar mi ubicación' })

test.describe('Alta de bodega con mapa', () => {
  test('«Usar mi ubicación» pone el pin, acerca el mapa, completa la dirección y se guarda con pocos toques', async ({ page }) => {
    await permitirUbicacion(page)
    await abrirAlta(page)
    let cuerpo: Record<string, unknown> | null = null
    await page.route('**/api/bodegas', (route) => {
      if (route.request().method() !== 'POST') return route.fallback()
      cuerpo = route.request().postDataJSON() as Record<string, unknown>
      return json(route, { success: true, data: { id: 2 } })
    })
    const teselas: string[] = []
    page.on('request', (r) => { if (r.url().includes('tile.openstreetmap.org')) teselas.push(new URL(r.url()).pathname) })

    await usarUbicacion(page).click()

    await expect(page.getByAltText('Punto de recolección de la bodega').or(page.locator('.leaflet-marker-icon'))).toBeVisible()
    await esperarDivision(page, 'San José', 'Escazú', 'San Rafael')
    await expect(page.getByText('Completamos provincia, cantón y distrito según el punto.')).toBeVisible()
    await expect.poll(() => teselas.some((ruta) => ruta.startsWith('/17/'))).toBe(true)

    await page.getByLabel('Dirección exacta', { exact: true }).fill('Frente al parque')
    await page.getByRole('button', { name: 'Guardar bodega' }).click()
    await expect(page).toHaveURL(/\/pyme\/bodegas$/)
    expect(cuerpo).toMatchObject({
      nombreBodega: 'Bodega principal',
      telefono: '+50600000006',
      provincia: 'San José',
      canton: 'Escazú',
      distrito: 'San Rafael',
      latitud: '9.9189',
      longitud: '-84.1399',
    })
  })

  test('sin permiso explica cómo encender la ubicación y deja seguir a mano', async ({ page }) => {
    await page.context().clearPermissions()
    const { consultas } = await abrirAlta(page)
    await usarUbicacion(page).click()
    await expect(page.getByRole('alert').filter({ hasText: 'La ubicación está apagada o bloqueada' })).toBeVisible({ timeout: 20_000 })
    expect(consultas()).toBe(0)
    await tocarMapa(page)
    await expect(page.getByText('La ubicación está apagada o bloqueada')).toHaveCount(0)
    await esperarDivision(page, 'San José', 'Escazú', 'San Rafael')
  })

  test('si no se puede averiguar la dirección, el pin queda y se pide elegirla', async ({ page }) => {
    await permitirUbicacion(page)
    await abrirAlta(page, { estadoDireccion: 500 })
    await usarUbicacion(page).click()
    await expect(page.getByText(/El punto quedó marcado, pero no pudimos averiguar la dirección/)).toBeVisible()
    await expect(page.locator('.leaflet-marker-icon')).toBeVisible()
    await esperarDivision(page, '', '', '')
  })

  test('mover el pin actualiza lo automático, pero no lo que se eligió a mano', async ({ page }) => {
    const { consultas } = await abrirAlta(page, { direcciones: [ESCAZU, BELEN] })
    await tocarMapa(page)
    await esperarDivision(page, 'San José', 'Escazú', 'San Rafael')
    await tocarMapa(page, 40)
    await esperarDivision(page, 'Heredia', 'Belén', 'San Antonio')

    const centrado = page.waitForRequest((r) => r.url().includes('/search'))
    await page.getByRole('combobox', { name: /^Distrito/ }).selectOption('La Ribera')
    await centrado
    await tocarMapa(page, -40)
    await page.waitForTimeout(1500)
    // Dos direcciones inversas del pin y una búsqueda para centrar el distrito elegido.
    expect(consultas()).toBe(3)
    await esperarDivision(page, 'Heredia', 'Belén', 'La Ribera')
  })

  test('completar lo que faltó no aleja el mapa ni avisa; cambiar la zona sí avisa', async ({ page }) => {
    await permitirUbicacion(page)
    const { consultas } = await abrirAlta(page, { direcciones: [{ state: 'Provincia San José', county: 'Cantón Escazú' }] })
    await usarUbicacion(page).click()
    await expect(page.getByRole('combobox', { name: /^Cantón/ })).toHaveValue('Escazú')
    await page.getByRole('combobox', { name: /^Distrito/ }).selectOption('San Rafael')
    await page.waitForTimeout(1500)
    expect(consultas()).toBe(1)
    await expect(page.getByText(/sean de la misma zona/)).toHaveCount(0)

    await page.getByRole('combobox', { name: /^Distrito/ }).selectOption('San Antonio')
    await expect(page.getByRole('alert').filter({ hasText: 'sean de la misma zona' })).toBeVisible()
  })

  test('una búsqueda de zona que responde tarde no saca el mapa de encima del pin', async ({ page }) => {
    await permitirUbicacion(page)
    await abrirAlta(page)
    let respondidas = 0
    await page.route('https://nominatim.openstreetmap.org/search**', async (route) => {
      await new Promise((resolver) => setTimeout(resolver, 3000))
      respondidas += 1
      // El pedido ya puede estar cancelado por la pantalla.
      await json(route, [{ display_name: 'Lejos', lat: '10.6', lon: '-85.4' }]).catch(() => {})
    })
    const pedida = page.waitForRequest((r) => r.url().includes('/search'))
    await page.getByRole('combobox', { name: /^Provincia/ }).selectOption('Heredia')
    await page.getByRole('combobox', { name: /^Cantón/ }).selectOption('Belén')
    await pedida
    await usarUbicacion(page).click()
    await expect(page.locator('.leaflet-marker-icon')).toBeVisible()
    await expect.poll(() => respondidas).toBeGreaterThan(0)
    await page.waitForTimeout(800)
    const mapa = (await page.getByTestId('mapa-bodega').boundingBox())!
    const pin = (await page.locator('.leaflet-marker-icon').boundingBox())!
    expect(Math.abs(pin.x + pin.width / 2 - (mapa.x + mapa.width / 2))).toBeLessThan(mapa.width / 4)
  })

  test('muestra la atribución de OSM y no se desborda en el celular', async ({ page }) => {
    await abrirAlta(page)
    await expect(page.getByRole('link', { name: 'OpenStreetMap' })).toBeVisible()
    const ancho = await page.evaluate(() => document.documentElement.scrollWidth)
    expect(ancho).toBeLessThanOrEqual(390)
  })

  test('sin GPS ni mapa: se puede pegar un punto desde «Otras formas»', async ({ page }) => {
    await abrirAlta(page)
    await page.getByText('Otras formas de marcar el punto').click()
    await page.getByLabel('Pegá el enlace de Google Maps o las coordenadas').fill('48.8, 2.3')
    await page.getByRole('button', { name: 'Fijar punto' }).click()
    await expect(page.getByRole('alert').filter({ hasText: 'fuera de Costa Rica' })).toBeVisible()
    await page.getByLabel('Pegá el enlace de Google Maps o las coordenadas').fill('9.9189, -84.1399')
    await page.getByRole('button', { name: 'Fijar punto' }).click()
    await esperarDivision(page, 'San José', 'Escazú', 'San Rafael')
  })
})
