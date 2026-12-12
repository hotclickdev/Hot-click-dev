import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

function auth(rol: string) {
  return {
    state: {
      token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol }),
      refreshToken: null,
      userId: 1,
      userEmail: `${rol.toLowerCase()}@hotclick.test`,
      userRole: rol,
      userName: rol,
      empresaId: rol === 'ADMIN' ? null : 1,
      empresaSlug: 'demo',
      empresaNombre: 'Demo',
      permissions: [],
      roles: [rol],
    },
    version: 0,
  }
}

async function mockApi(page: Page) {
  await page.route('**/api/**', async (route) => {
    const url = route.request().url()
    if (url.includes('/admin/moderacion/resumen')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          success: true,
          data: { empresas: 1, ofertas: 0, recolecciones: 0, sinpe: 2, testimonios: 0, payouts: 0, reportesProducto: 0, cuentasCobro: 0, total: 3 },
        }),
      })
      return
    }
    if (url.includes('/admin/empresas/') && route.request().method() === 'PUT') {
      await route.fulfill({ status: 400, contentType: 'application/json', body: JSON.stringify({ success: false, message: 'Motivo obligatorio' }) })
      return
    }
    if (/\/admin\/empresas\/\d+/.test(url)) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          success: true,
          data: { id: 7, nombreComercial: 'Taller Sol', slug: 'taller-sol', estadoEmpresa: 'ACTIVO', plan: 'PYME', visibilidadPublica: true },
        }),
      })
      return
    }
    if (url.includes('/admin/empresas')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          success: true,
          data: [{ id: 7, nombreComercial: 'Taller Sol', slug: 'taller-sol', estadoEmpresa: 'ACTIVO', plan: 'PYME', visibilidadPublica: true }],
        }),
      })
      return
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [] }) })
  })
}

test.describe('Consola de plataforma', () => {
  test('el operador ve los ocho dominios y una cola', async ({ page }) => {
    await mockApi(page)
    await page.addInitScript((sesion) => {
      localStorage.setItem('hotclick-auth', JSON.stringify(sesion))
      localStorage.setItem('hc-mm-v1-off', '1')
      localStorage.setItem('hc-admin-tour-v4-done', '1')
      localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
        analytics: false,
        advertising: false,
        functional: true,
        timestamp: Date.now(),
      }))
    }, auth('ADMIN'))
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.goto('/plataforma', { waitUntil: 'domcontentloaded' })

    await expect(page.getByRole('heading', { name: 'Inicio' })).toBeVisible()
    const nav = page.getByRole('navigation', { name: 'Dominios de HotClick' })
    for (const nombre of ['Inicio', 'Tiendas', 'Pedidos', 'Quincena', 'Revisar', 'CRM', 'Control', 'Campo', 'Acceso', 'IA', 'Reglas', 'Contador IA']) {
      // «IA» no debe coincidir con «Contador IA»: el nombre empieza por la etiqueta (después puede ir la insignia).
      await expect(nav.getByRole('link', { name: new RegExp(`^${nombre}`) })).toBeVisible()
    }
    await expect(page.getByText('Visitas').first()).toBeVisible()
    await expect(page.getByRole('link', { name: 'Altas' })).toHaveCount(0)
    await expect(page.getByText('Tiendas activas')).toHaveCount(0)

    await nav.getByRole('link', { name: 'Tiendas', exact: true }).click()
    await expect(page.getByRole('link', { name: 'Taller Sol' })).toBeVisible()
    await page.getByRole('link', { name: 'Taller Sol' }).click()
    await expect(page.getByRole('heading', { name: 'Taller Sol' })).toBeVisible()
    await page.getByRole('button', { name: 'Suspender' }).click()
    await expect(page.getByText('Escribí el motivo antes de suspender o inactivar.')).toBeVisible()
  })

  test('cada ventana del mapa abre su título', async ({ page }) => {
    await mockApi(page)
    await page.addInitScript((sesion) => {
      localStorage.setItem('hotclick-auth', JSON.stringify(sesion))
      localStorage.setItem('hc-mm-v1-off', '1')
      localStorage.setItem('hc-admin-tour-v4-done', '1')
      localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
        analytics: false, advertising: false, functional: true, timestamp: Date.now(),
      }))
    }, auth('ADMIN'))
    const rutas: Array<[string, string]> = [
      ['/plataforma/pedidos', 'Pedidos'],
      ['/plataforma/dinero', 'Quincena'],
      ['/plataforma/moderacion', 'Revisar'],
      ['/plataforma/crm', 'CRM'],
      ['/plataforma/control', 'Control'],
      ['/plataforma/operacion', 'Campo'],
      ['/plataforma/seguridad', 'Acceso'],
      ['/plataforma/ia', 'IA'],
      ['/plataforma/reglas', 'Reglas'],
      ['/plataforma/cuenta', 'Cuenta'],
    ]
    for (const [ruta, titulo] of rutas) {
      await page.setViewportSize({ width: 1440, height: 900 })
      await page.goto(ruta, { waitUntil: 'domcontentloaded' })
      await expect(page.getByRole('heading', { name: titulo, exact: true })).toBeVisible()
      await page.setViewportSize({ width: 390, height: 844 })
      await expect(page.getByRole('heading', { name: titulo, exact: true })).toBeVisible()
    }
  })

  test('el vendedor no entra a la consola', async ({ page }) => {
    await mockApi(page)
    await page.addInitScript((sesion) => {
      localStorage.setItem('hotclick-auth', JSON.stringify(sesion))
      localStorage.setItem('hc-mm-v1-off', '1')
    }, auth('EMPRENDEDOR'))
    await page.goto('/plataforma', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor/)
    await expect(page.getByRole('navigation', { name: 'Dominios de HotClick' })).toHaveCount(0)
  })
})

/* QA del rediseño (Fase 6, PR #680): teclado, interruptores y acciones que no deben cambiar con el estilo nuevo. */
const FACTURA_RECIBIDA = {
  id: 1, empresaId: 7, nombreNegocio: 'Taller Sol', periodoDesde: '2026-11-01', periodoHasta: '2026-11-15', montoCrc: 28120,
  fechaLimite: '2026-11-22', diasRestantes: 3, estado: 'RECIBIDA', clave: '506', totalFacturaCrc: 28120, totalIvaCrc: null,
  errores: [], avisos: [], fechaRecibida: null, respuestaHacienda: null, recordatorios: 1, ultimoRecordatorio: null,
  mensajeReceptorEstado: null, fechaLimiteMensajeReceptor: null, desglose: [], cedulaEmisor: null, revisada: false,
  fechaRevision: null, tieneXml: true, tieneRespuestaHacienda: false, mensajeReceptorDetalle: null,
}
const REGLAS_FISCALES = {
  regimen: 'SIMPLIFICADO', extraNoInscritoPct: 14, diasEnviarFactura: 7, onvoPagoMinimoCrc: 500, onvoCostoPagoCrc: 0,
  mensajeReceptorHabilitado: false, toleranciaFacturaNegocioCrc: 1, baseFacturaNegocio: 'NETO',
}

async function consolaConEscrituras(page: Page) {
  const escrituras: string[] = []
  await page.route('**/api/**', async (route) => {
    const req = route.request()
    const url = req.url()
    if (req.method() !== 'GET') escrituras.push(`${req.method()} ${new URL(url).pathname} ${req.postData() ?? ''}`.trim())
    let data: unknown = []
    if (url.includes('/admin/facturas-negocio') && req.method() === 'GET') {
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: { contenido: [FACTURA_RECIBIDA], pagina: 0, totalPaginas: 1, total: 1 } }) })
      return
    }
    if (/\/admin\/facturas-negocio\/\d+\/(aprobar|rechazar)/.test(url) && req.method() === 'POST') {
      // El servidor devuelve la factura actualizada; aquí queda igual para poder probar aprobar y luego rechazar.
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: FACTURA_RECIBIDA }) })
      return
    }
    if (url.includes('/admin/configuracion/fiscal')) data = REGLAS_FISCALES
    if (url.includes('/admin/configuracion/onvo-cobro')) data = { cobroANombreNegocio: false, enlacesPago: false }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
  })
  await page.addInitScript((sesion) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(sesion))
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, advertising: false, functional: true, timestamp: Date.now() }))
  }, auth('ADMIN'))
  return escrituras
}

test.describe('Consola de plataforma: rediseño sin regresiones', () => {
  test('el panel lateral de una factura se maneja con teclado y aprueba o rechaza igual que antes', async ({ page }) => {
    const escrituras = await consolaConEscrituras(page)
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/plataforma/facturas-negocios', { waitUntil: 'domcontentloaded' })

    const abrir = page.getByRole('button', { name: 'Taller Sol' })
    await abrir.focus()
    await page.keyboard.press('Enter')
    const panel = page.getByRole('dialog', { name: 'Taller Sol' })
    await expect(panel).toBeVisible()
    await expect(panel).toBeFocused()
    await page.keyboard.press('Escape')
    await expect(panel).toHaveCount(0)
    await expect(abrir).toBeFocused()

    await abrir.click()
    await panel.getByRole('button', { name: 'Aprobar factura' }).click()
    await expect.poll(() => escrituras).toContain('POST /api/admin/facturas-negocio/1/aprobar')
    await panel.getByLabel('Motivo si la rechazás').fill('El monto no coincide')
    await panel.getByRole('button', { name: 'Rechazar', exact: true }).click()
    await expect.poll(() => escrituras).toContain('POST /api/admin/facturas-negocio/1/rechazar {"motivo":"El monto no coincide"}')
    await panel.getByRole('button', { name: 'Cerrar' }).click()
    await expect(panel).toHaveCount(0)
  })

  test('los interruptores de Reglas son switches con nombre y guardan el mismo cuerpo', async ({ page }) => {
    const escrituras = await consolaConEscrituras(page)
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.goto('/plataforma/reglas', { waitUntil: 'domcontentloaded' })
    await page.getByRole('tab', { name: 'Fiscal' }).click()

    const receptor = page.getByRole('switch', { name: 'Enviar el mensaje receptor a Hacienda' })
    await expect(receptor).not.toBeChecked()
    await receptor.focus()
    await page.keyboard.press('Space')
    await expect(receptor).toBeChecked()
    await page.getByRole('button', { name: 'Guardar reglas' }).click()
    await expect.poll(() => escrituras.find((e) => e.startsWith('PUT /api/admin/configuracion/fiscal')) ?? '').toContain('"mensajeReceptorHabilitado":true')

    const cobro = page.getByRole('switch', { name: /Cobrar a nombre del negocio/ })
    await cobro.check()
    await page.getByRole('region', { name: 'Interruptores del cobro por ONVO' }).getByRole('button', { name: 'Guardar' }).click()
    await expect.poll(() => escrituras).toContain('PUT /api/admin/configuracion/onvo-cobro {"cobroANombreNegocio":true,"enlacesPago":false}')
  })

  test('la hoja de confirmación atrapa el foco, cierra con Esc y devuelve el foco al disparador', async ({ page }) => {
    const escrituras = await consolaConEscrituras(page)
    // Registrada después: Playwright prueba primero la última ruta.
    await page.route('**/api/admin/consola/pedidos/1', (route) => route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: { id: 1, estado: 'PAGADO', total: 12500, items: [] } }),
    }))
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.goto('/plataforma/pedidos/1', { waitUntil: 'domcontentloaded' })

    const abrir = page.getByRole('button', { name: 'Reembolsar por ONVO' })
    await abrir.focus()
    await page.keyboard.press('Enter')
    const hoja = page.getByRole('dialog', { name: '¿Devolvés el pago por ONVO?' })
    await expect(hoja).toBeVisible()
    const cancelar = hoja.getByRole('button', { name: 'Cancelar' })
    const confirmar = hoja.getByRole('button', { name: 'Sí, reembolsar' })
    await expect(cancelar).toBeFocused()

    // Tab y Mayús+Tab dan la vuelta entre los dos botones; el foco nunca sale del diálogo.
    for (const [tecla, esperado] of [['Tab', confirmar], ['Tab', cancelar], ['Tab', confirmar], ['Shift+Tab', cancelar], ['Shift+Tab', confirmar]] as const) {
      await page.keyboard.press(tecla)
      await expect(esperado).toBeFocused()
    }

    await page.keyboard.press('Escape')
    await expect(hoja).toHaveCount(0)
    await expect(abrir).toBeFocused()
    expect(escrituras.filter((e) => e.includes('reembolso'))).toEqual([])

    // Cancelar con el ratón también devuelve el foco.
    await abrir.click()
    await hoja.getByRole('button', { name: 'Cancelar' }).click()
    await expect(hoja).toHaveCount(0)
    await expect(abrir).toBeFocused()
  })

  test('el diálogo de impago atrapa el foco, cierra con Esc y devuelve el foco al disparador', async ({ page }) => {
    const escrituras = await consolaConEscrituras(page)
    await page.route('**/api/admin/suspensiones', (route) => route.fulfill({
      status: 200,
      contentType: 'application/json',
      // Sin "success": el cliente lo devuelve tal cual y panelDe lee body.data.
      body: JSON.stringify({
        data: { diasGracia: 5, diasExtension: 3, enGracia: [{ empresaId: 7, nombreEmpresa: 'Taller Sol', diasRestantes: 2 }], suspendidas: [] },
      }),
    }))
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.goto('/plataforma/dinero/impago', { waitUntil: 'domcontentloaded' })

    const abrir = page.getByRole('button', { name: 'Suspender', exact: true })
    await abrir.focus()
    await page.keyboard.press('Enter')
    const dialogo = page.getByRole('dialog', { name: '¿Suspender Taller Sol?' })
    await expect(dialogo).toBeVisible()
    const motivo = dialogo.getByRole('textbox', { name: 'Motivo (obligatorio)' })
    const cancelar = dialogo.getByRole('button', { name: 'Cancelar' })
    await expect(motivo).toBeFocused()

    // Sin motivo, Suspender está deshabilitado: Tab da la vuelta entre el motivo y Cancelar.
    for (const [tecla, esperado] of [['Tab', cancelar], ['Tab', motivo], ['Shift+Tab', cancelar], ['Shift+Tab', motivo]] as const) {
      await page.keyboard.press(tecla)
      await expect(esperado).toBeFocused()
    }
    // Con motivo, Suspender entra en el ciclo.
    await motivo.fill('Sin pago del plan')
    const suspender = dialogo.getByRole('button', { name: 'Suspender', exact: true })
    for (const esperado of [suspender, cancelar, motivo]) {
      await page.keyboard.press('Tab')
      await expect(esperado).toBeFocused()
    }

    await page.keyboard.press('Escape')
    await expect(dialogo).toHaveCount(0)
    await expect(abrir).toBeFocused()
    expect(escrituras.filter((e) => e.includes('/suspensiones/'))).toEqual([])

    // Cancelar con el ratón también devuelve el foco.
    await abrir.click()
    await dialogo.getByRole('button', { name: 'Cancelar' }).click()
    await expect(dialogo).toHaveCount(0)
    await expect(abrir).toBeFocused()
  })

  test('el menú de la cuenta abre con Enter y cierra con Esc', async ({ page }) => {
    await consolaConEscrituras(page)
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/plataforma', { waitUntil: 'domcontentloaded' })
    const cuenta = page.getByRole('button', { name: /^Cuenta de/ })
    await cuenta.focus()
    await page.keyboard.press('Enter')
    await expect(page.getByRole('menu')).toBeVisible()
    await expect(cuenta).toHaveAttribute('aria-expanded', 'true')
    await page.keyboard.press('Escape')
    await expect(page.getByRole('menu')).toHaveCount(0)
    await expect(cuenta).toHaveAttribute('aria-expanded', 'false')
  })

  test('las pantallas rediseñadas no desbordan a 360 px', async ({ page }) => {
    await consolaConEscrituras(page)
    await page.setViewportSize({ width: 360, height: 780 })
    for (const [ruta, titulo] of [
      ['/plataforma', 'Inicio'], ['/plataforma/negocios', 'Tiendas'], ['/plataforma/facturas-negocios', 'Facturas de negocios'],
      ['/plataforma/reglas', 'Reglas'], ['/plataforma/cuenta', 'Cuenta'],
    ] as const) {
      await page.goto(ruta, { waitUntil: 'domcontentloaded' })
      await expect(page.getByRole('heading', { name: titulo, exact: true })).toBeVisible()
      const desborde = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
      expect(desborde, `${ruta} desborda`).toBeLessThanOrEqual(0)
    }
  })
})
