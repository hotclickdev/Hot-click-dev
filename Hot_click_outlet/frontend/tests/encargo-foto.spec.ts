import { test, expect, type Page, type Route } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==', 'base64')
const REFERENCIA = '/api/servicios/fotos/00000000-0000-0000-0000-000000000001.png'
const NEGOCIOS = ['Casa Luna', 'Taller Sol', 'Bazar Norte', 'Mueblería Sur'].map((nombre, i) => ({
  slug: `negocio-${i + 1}`, nombre, logoUrl: null, categoria: 'Hogar', plan: 'PYME', productos: 4,
}))

type Opciones = { productos?: unknown[]; confianza?: string; analisisDisponible?: boolean; avisar?: boolean; negocios?: unknown[] }

const json = (route: Route, data: unknown, status = 200) =>
  route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(data) })

function jwtSinFirmar(rol: string) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc({ exp: Math.floor(Date.now() / 1000) + 3600, rol })}.x`
}

async function preparar(page: Page, rol?: string) {
  await page.addInitScript((sesion) => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, advertising: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    if (sesion) localStorage.setItem('hotclick-auth', JSON.stringify(sesion))
  }, rol ? {
    state: {
      token: jwtSinFirmar(rol), refreshToken: null, userId: 1, userEmail: 'prueba@hotclick.test', userRole: rol, userName: 'Prueba',
      empresaId: null, empresaSlug: null, empresaNombre: null, permissions: [], roles: [rol],
    },
    version: 0,
  } : null)
}

async function simular(page: Page, o: Opciones = {}) {
  const visto = { encargos: [] as Array<Record<string, unknown>>, fotos: 0, solicitudes: 0 }
  await page.route('**/api/**', async (route) => {
    const { pathname } = new URL(route.request().url())
    if (pathname === '/api/public/shopping-assistant/search-by-image') {
      return json(route, {
        analisis: { etiquetaPrincipal: 'Silla', categoria: 'Muebles' },
        productos: o.productos ?? [], encontrado: Boolean(o.productos?.length), confianza: o.confianza ?? 'NINGUNA',
        analisisDisponible: o.analisisDisponible ?? true,
        encargos: { avisarNegocios: o.avisar ?? false, maxNegocios: 3, negocios: o.negocios ?? NEGOCIOS },
      })
    }
    if (pathname === '/api/servicios/fotos') {
      visto.fotos += 1
      return json(route, { success: true, data: { url: REFERENCIA } })
    }
    if (pathname === '/api/servicios' && route.request().method() === 'POST') visto.solicitudes += 1
    if (pathname === '/api/public/encargos-foto') {
      visto.encargos.push(route.request().postDataJSON() as Record<string, unknown>)
      return json(route, { success: true, data: { id: 9 } })
    }
    return json(route, { success: true, data: [] })
  })
  return visto
}

async function subir(page: Page) {
  await page.goto('/buscar/foto', { waitUntil: 'domcontentloaded' })
  await page.locator('input[type=file]').last().setInputFiles({ name: 'silla.png', mimeType: 'image/png', buffer: PNG })
}

const sinDesborde = async (page: Page) =>
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0)

for (const [nombre, width, height] of [['móvil', 390, 844], ['escritorio', 1440, 900]] as const) {
  test(`${nombre}: sin coincidencia muestra las dos salidas y el invitado deja un encargo sin foto`, async ({ page }, testInfo) => {
    await page.setViewportSize({ width, height })
    await preparar(page)
    const visto = await simular(page)
    await subir(page)

    await expect(page.getByRole('heading', { name: 'Dejar un encargo' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Negocios que podrían ofrecerlo' })).toBeVisible()
    await expect(page.getByRole('link', { name: /Casa Luna/ })).toHaveAttribute('href', '/tienda/negocio-1')
    await sinDesborde(page)

    await page.getByRole('button', { name: 'Dejar un encargo' }).click()
    const descripcion = page.getByLabel('¿Qué producto buscás?')
    await expect(descripcion).toHaveValue('Busco un producto como el de la foto: Silla, Muebles.')
    await expect(page.getByText(/Avisar a negocios/)).toHaveCount(0)
    await expect(page.getByLabel(/Adjuntar la foto/)).not.toBeChecked()
    await expect(page.getByLabel(/Acepto que HotClick use estos datos/)).not.toBeChecked()

    // Sin contacto ni permiso no sale nada, y el foco va al primer problema.
    await page.getByRole('button', { name: 'Enviar encargo' }).click()
    await expect(page.getByText('Dejanos un correo válido o un teléfono.')).toBeVisible()
    await expect(page.getByLabel('Correo', { exact: true })).toBeFocused()
    await expect(page.getByText('Necesitamos tu permiso para guardar el encargo.')).toBeVisible()
    expect(visto.encargos).toHaveLength(0)

    await descripcion.fill('Silla verde de madera')
    await page.getByLabel('Cantidad (opcional)').fill('2')
    await page.getByLabel('Presupuesto en colones (opcional)').fill('17.500')
    await page.getByLabel('Correo', { exact: true }).fill('comprador@example.com')
    await page.getByLabel(/Acepto que HotClick use estos datos/).check()
    for (const casilla of [/Adjuntar la foto/, /Acepto que HotClick/]) {
      const caja = await page.locator('label', { hasText: casilla }).boundingBox()
      expect(caja!.height).toBeGreaterThanOrEqual(44)
    }
    await sinDesborde(page)
    await page.screenshot({ path: testInfo.outputPath(`encargo-${width}.png`), fullPage: true })
    await page.getByRole('button', { name: 'Enviar encargo' }).click()

    await expect(page.getByText('Listo. Recibimos tu encargo.')).toBeVisible()
    expect(visto).toMatchObject({ fotos: 0, solicitudes: 0 })
    expect(visto.encargos).toEqual([{
      descripcion: 'Silla verde de madera', cantidad: 2, presupuesto: 17500, correo: 'comprador@example.com', telefono: null,
      foto: null, aceptaFoto: false, aceptaPrivacidad: true, autorizaAvisar: false, negocios: [],
    }])
  })
}

test('con cuenta: no pide contacto, adjunta la foto si acepta y avisa como mucho a 3 negocios', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await preparar(page, 'CLIENTE')
  const visto = await simular(page, { avisar: true })
  await subir(page)
  await page.getByRole('button', { name: 'Dejar un encargo' }).click()
  await expect(page.getByLabel('Correo', { exact: true })).toHaveCount(0)
  for (const n of NEGOCIOS.slice(0, 3)) await page.getByRole('checkbox', { name: n.nombre }).check()
  await expect(page.getByRole('checkbox', { name: 'Mueblería Sur' })).toBeDisabled()
  await page.getByLabel(/Adjuntar la foto/).check()
  await page.getByLabel(/Acepto que HotClick use estos datos/).check()
  await page.getByRole('button', { name: 'Enviar encargo' }).click()
  await expect(page.getByRole('link', { name: 'Ver mis solicitudes' })).toHaveAttribute('href', '/servicios?vista=solicitudes')
  expect(visto.fotos).toBe(1)
  expect(visto.encargos[0]).toMatchObject({
    foto: REFERENCIA, aceptaFoto: true, autorizaAvisar: true, correo: null, telefono: null, negocios: ['negocio-1', 'negocio-2', 'negocio-3'],
  })
})

test('confianza baja: dice que son parecidos y «No es este» abre las dos salidas', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await preparar(page)
  await simular(page, { confianza: 'BAJA', productos: [{ id: 1, nombre: 'Banco', precio: 9000, imagenUrl: null, similarity: 67 }] })
  await subir(page)
  await expect(page.getByTestId('foto-baja-confianza')).toContainText('parecidos, no exactos')
  await expect(page.getByText('Muy parecido')).toHaveCount(0)
  await expect(page.getByTestId('foto-encargo')).toHaveCount(0)
  await page.getByRole('button', { name: 'No es este' }).click()
  await expect(page.getByTestId('foto-encargo')).toBeVisible()
  await expect(page.getByRole('heading', { name: '¿Este es el producto que buscabas?' })).toHaveCount(0)
})

test('sin análisis disponible igual se puede dejar un encargo', async ({ page }) => {
  await preparar(page)
  await simular(page, { analisisDisponible: false, negocios: [] })
  await subir(page)
  await expect(page.getByTestId('foto-no-disponible')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Dejar un encargo' })).toBeVisible()
  await expect(page.getByText('Todavía no hay un negocio que venda algo parecido.')).toBeVisible()
})

const ENCARGO = {
  id: 9, estado: 'PENDIENTE', descripcion: 'Silla verde', cantidad: 2, presupuesto: '₡17.500', foto: null, nombre: null,
  correo: 'comprador@example.com', telefono: null, conCuenta: false, notaInterna: null, respuesta: null, respondidoEn: null,
  fecha: '2026-12-22T10:00:00', negocios: [{ slug: 'negocio-1', nombre: 'Casa Luna', estado: 'AUTORIZADO' }],
}

for (const [nombre, width, height] of [['móvil', 390, 844], ['escritorio', 1440, 900]] as const) {
  test(`bandeja ${nombre}: el admin cambia el estado, anota, responde y libera el aviso`, async ({ page }, testInfo) => {
    await page.setViewportSize({ width, height })
    await preparar(page, 'ADMIN')
    let encargo: Record<string, unknown> = { ...ENCARGO }
    const llamadas: string[] = []
    await page.route('**/api/**', async (route) => {
      const { pathname, searchParams } = new URL(route.request().url())
      if (!pathname.startsWith('/api/admin/encargos-foto')) return json(route, { success: true, data: [] })
      const metodo = route.request().method()
      if (metodo === 'GET') {
        llamadas.push(`GET ${searchParams.get('filtro')}`)
        return json(route, { success: true, data: { content: [encargo], totalPages: 1 } })
      }
      const cuerpo = route.request().postData() ? (route.request().postDataJSON() as Record<string, unknown>) : {}
      llamadas.push(`${metodo} ${pathname.split('encargos-foto')[1]} ${JSON.stringify(cuerpo)}`)
      if (metodo === 'PUT') {
        encargo = { ...encargo, ...cuerpo }
        return json(route, { success: true, data: encargo })
      }
      if (pathname.endsWith('/responder')) {
        encargo = { ...encargo, respuesta: cuerpo.mensaje }
        return json(route, { success: true, data: { encargo, correoEnviado: true } })
      }
      return json(route, { success: true, data: { enviados: 1, pendientes: 0 } })
    })
    await page.goto('/plataforma/operacion/encargos', { waitUntil: 'domcontentloaded' })
    const tarjeta = page.getByTestId('bandeja-encargos')
    await expect(tarjeta.getByText('Silla verde')).toBeVisible()
    await expect(tarjeta.getByText('comprador@example.com')).toBeVisible()
    await sinDesborde(page)

    await tarjeta.getByLabel('Estado').selectOption('EN_BUSQUEDA')
    await expect(tarjeta.getByText('Guardado.')).toBeVisible()
    await tarjeta.getByLabel(/Nota interna/).fill('Preguntar mañana')
    await tarjeta.getByRole('button', { name: 'Guardar nota' }).click()
    await expect(tarjeta.getByRole('button', { name: 'Guardar nota' })).toBeDisabled()
    await tarjeta.getByLabel('Respuesta al comprador').fill('Ya la encontramos')
    await tarjeta.getByRole('button', { name: 'Responder' }).click()
    await expect(tarjeta.getByText('Respuesta guardada y enviada por correo.')).toBeVisible()
    await tarjeta.getByRole('button', { name: 'Avisar a los negocios' }).click()
    await expect(tarjeta.getByText('Casa Luna · avisado')).toBeVisible()
    await expect(tarjeta.getByRole('button', { name: 'Avisar a los negocios' })).toHaveCount(0)
    await page.screenshot({ path: testInfo.outputPath(`bandeja-${width}.png`), fullPage: true })

    expect(llamadas.filter((l) => !l.startsWith('GET'))).toEqual([
      'PUT /9 {"estado":"EN_BUSQUEDA"}',
      'PUT /9 {"notaInterna":"Preguntar mañana"}',
      'POST /9/responder {"mensaje":"Ya la encontramos"}',
      'POST /9/avisar-negocios {}',
    ])
  })
}

test('bandeja con los encargos apagados: lo dice en vez de mostrar un error', async ({ page }) => {
  await preparar(page, 'ADMIN')
  await page.route('**/api/**', (route) => (route.request().url().includes('/admin/encargos-foto')
    ? json(route, { success: false, message: 'Recurso no encontrado' }, 404)
    : json(route, { success: true, data: [] })))
  await page.goto('/plataforma/operacion/encargos', { waitUntil: 'domcontentloaded' })
  await expect(page.getByText(/Los encargos desde la foto están apagados/)).toBeVisible()
})
