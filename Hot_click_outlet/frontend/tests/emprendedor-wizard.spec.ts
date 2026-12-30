import { test, expect, type Page, type Route } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

function payloadAuth() {
  return {
    state: {
      token: jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'EMPRENDEDOR' }),
      refreshToken: null,
      userId: 1,
      userEmail: 'emprendedor@hotclick.test',
      userRole: 'EMPRENDEDOR',
      userName: 'Emprendedor',
      empresaId: 1,
      empresaSlug: 'demo',
      empresaNombre: 'Demo',
      permissions: [],
      roles: ['EMPRENDEDOR'],
      // El store ya no asume el correo verificado. Esta sesión es un dueño que el servidor marcó verificado.
      correoVerificado: true,
    },
    version: 0,
  }
}

async function entrarEmprendedor(page: Page) {
  await page.route('**/api/**', async (route: Route) => {
    const path = new URL(route.request().url()).pathname
    if (path.includes('/tenant/info')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: { planNombre: 'EMPRENDEDOR', features: {} } }),
      })
      return
    }
    if (path.includes('/categorias')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          success: true,
          data: [{ id: 1, nombreCategoria: 'Ropa' }, { id: 2, nombreCategoria: 'Tech' }],
        }),
      })
      return
    }
    if (path.endsWith('/api/bodegas') && route.request().method() === 'GET') {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          success: true,
          data: [{ id: 1, nombreBodega: 'Principal', direccionExacta: 'Calle 1', productosActivos: 0 }],
        }),
      })
      return
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: [] }),
    })
  })
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
      analytics: false,
      functional: true,
      timestamp: Date.now(),
    }))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
  }, payloadAuth())
  await page.setViewportSize({ width: 390, height: 844 })
}

async function abrirDetallePedido(page: Page, estado: string) {
  await page.route('**/api/**', async (route: Route) => {
    const path = new URL(route.request().url()).pathname
    if (path.includes('/tenant/info')) {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: { planNombre: 'EMPRENDEDOR', features: {} } }),
      })
      return
    }
    if (path.includes('/pedidos') && route.request().method() === 'GET') {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify([{
          id: 3001,
          nombreCliente: 'Ana Jiménez',
          total: 18500,
          estado,
          fechaCreacion: '26/08/2026',
          direccionEntrega: 'Heredia, CR',
          items: [{ nombreProducto: 'Auriculares X200', cantidad: 1, precioUnitario: 18500 }],
        }]),
      })
      return
    }
    if (path.includes('/pedidos') && route.request().method() === 'PUT') {
      await route.fulfill({ status: 200, contentType: 'application/json', body: '{}' })
      return
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: [] }),
    })
  })
  await page.addInitScript((auth) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(auth))
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
      analytics: false,
      functional: true,
      timestamp: Date.now(),
    }))
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-mm-v1-welcome-done', '1')
  }, payloadAuth())
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto('/emprendedor/pedidos/3001', { waitUntil: 'domcontentloaded' })
}

test.describe('Wizard conversacional Emprendedor', () => {
  test('agregar producto: tipo → foto → identidad con validación', async ({ page }) => {
    await entrarEmprendedor(page)
    await page.goto('/emprendedor/productos/nuevo', { waitUntil: 'domcontentloaded' })
    await expect(page.getByText('Paso 1 de 5')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Tipo de producto' })).toBeVisible()

    await page.getByRole('link', { name: /Producto de catálogo/i }).click()
    await expect(page).toHaveURL(/productos\/nuevo\/catalogo/)
    await expect(page.getByText('Paso 2 de 5')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Foto del producto' })).toBeVisible()

    await page.getByRole('button', { name: 'Continuar' }).click()
    await expect(page.getByText('Paso 3 de 5')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Nombre y categoría' })).toBeVisible()

    await page.getByRole('button', { name: 'Continuar' }).click()
    await expect(page.getByText('Escribí el nombre del producto.')).toBeVisible()

    await page.getByLabel('Nombre del producto').fill('Camiseta test')
    await page.getByRole('button', { name: /Ropa/i }).click()
    await page.getByRole('button', { name: 'Continuar' }).click()
    await expect(page.getByText('Paso 4 de 5')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Precios' })).toBeVisible()
  })

  test('HotClick lo lleva: tres pasos, el primero es dónde pasamos a buscar (sin paso de zona)', async ({ page }) => {
    await entrarEmprendedor(page)
    await page.goto('/emprendedor/recoleccion', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: 'HotClick lo lleva' })).toBeVisible()
    await expect(page.getByText('Paso 1 de 3')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Dónde pasamos a buscar' })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Zona de servicio' })).toHaveCount(0)
  })

  test('nueva bodega va en una pantalla y método de cobro muestra progreso', async ({ page }) => {
    await entrarEmprendedor(page)
    await page.goto('/emprendedor/opciones/bodegas/nueva', { waitUntil: 'domcontentloaded' })
    await expect(page.getByLabel('Nombre de la bodega')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Guardar bodega' })).toBeVisible()
    await expect(page.getByText(/^Paso \d de \d$/)).toHaveCount(0)

    await page.goto('/emprendedor/opciones/cobro/nuevo', { waitUntil: 'domcontentloaded' })
    await expect(page.getByText('Paso 1 de 2')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Datos de la cuenta' })).toBeVisible()
    // El alta solo ofrece IBAN: no hay paso de tipo ni opción SINPE.
    await expect(page.getByRole('radio', { name: /SINPE Móvil/i })).toHaveCount(0)
    // El IBAN se escribe a la vista y en grupos de 4.
    const campo = page.getByLabel('IBAN')
    await campo.fill('cr21000012345678901234')
    await expect(campo).toHaveValue('CR21 0000 1234 5678 9012 34')
  })

  test('datos del negocio: wizard de 3 pasos', async ({ page }) => {
    await entrarEmprendedor(page)
    await page.goto('/emprendedor/apariencia?tab=negocio', { waitUntil: 'domcontentloaded' })
    // Dentro de «Tienda» el formulario suma la sección «Tú (responsable)»: 4 pasos.
    await expect(page.getByText('Paso 1 de 4')).toBeVisible({ timeout: 20_000 })
    await expect(page.getByRole('heading', { name: 'Identidad del negocio' })).toBeVisible()
  })

  test('editar producto: carga wizard con foto y progreso', async ({ page }) => {
    await page.route('**/api/**', async (route: Route) => {
      const path = new URL(route.request().url()).pathname
      if (path.includes('/tenant/info')) {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ success: true, data: { planNombre: 'EMPRENDEDOR', features: {} } }),
        })
        return
      }
      if (path.includes('/categorias')) {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ success: true, data: [{ id: 1, nombreCategoria: 'Ropa' }] }),
        })
        return
      }
      if (path.includes('/productos')) {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({
            content: [{
              id: 42,
              nombre: 'Camiseta Demo',
              precio: 9900,
              precioCompra: 5000,
              descripcion: 'Demo',
              stock: 3,
              visibleCatalogo: true,
              categoriaId: 1,
              categoriaNombre: 'Ropa',
              esPersonalizado: false,
            }],
          }),
        })
        return
      }
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: [] }),
      })
    })
    await page.addInitScript((auth) => {
      localStorage.setItem('hotclick-auth', JSON.stringify(auth))
      localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
        analytics: false,
        functional: true,
        timestamp: Date.now(),
      }))
      localStorage.setItem('hc-admin-tour-v4-done', '1')
      localStorage.setItem('hc-mm-v1-off', '1')
      localStorage.setItem('hc-mm-v1-welcome-done', '1')
    }, payloadAuth())
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/emprendedor/productos/42/editar', { waitUntil: 'domcontentloaded' })
    await expect(page.getByText('Paso 1 de 5')).toBeVisible({ timeout: 20_000 })
    await expect(page.getByRole('heading', { name: 'Foto del producto' })).toBeVisible()
    await page.getByRole('button', { name: 'Continuar' }).click()
    await expect(page.getByRole('heading', { name: 'Nombre y categoría' })).toBeVisible()
    await expect(page.getByLabel('Nombre del producto')).toHaveValue('Camiseta Demo')
  })

  test('perfil: la ruta vieja lleva a «Tienda» (Datos del negocio, 4 pasos)', async ({ page }) => {
    await entrarEmprendedor(page)
    await page.goto('/emprendedor/opciones/perfil', { waitUntil: 'domcontentloaded' })
    await expect(page).toHaveURL(/\/emprendedor\/apariencia\?tab=perfil/)
    await expect(page.getByRole('heading', { name: 'Tienda', level: 1 })).toBeVisible({ timeout: 20_000 })
    await expect(page.getByText('Paso 1 de 4')).toBeVisible({ timeout: 20_000 })
    await expect(page.getByRole('heading', { name: 'Identidad del negocio' })).toBeVisible()
  })

  test('detalle pedido: despachar (Figma 37:1780) marca enviado y vuelve al listado', async ({ page }) => {
    await abrirDetallePedido(page, 'PAGADO')
    await expect(page.getByRole('button', { name: 'Ya lo envié' })).toBeVisible({ timeout: 20_000 })
    await expect(page.getByText('Ana Jiménez')).toBeVisible()
    await expect(page.getByText('Por preparar')).toBeVisible()
    await expect(page.getByLabel(/guía/i)).toBeVisible()
    await page.getByRole('button', { name: 'Ya lo envié' }).click()
    await expect(page).toHaveURL(/\/emprendedor\/pedidos$/)
  })

  for (const estado of ['PENDIENTE', 'PENDIENTE_COMPROBANTE', 'PENDIENTE_APROBACION']) {
    test(`detalle pedido ${estado}: esperando pago, sin despachar`, async ({ page }) => {
      await abrirDetallePedido(page, estado)
      await expect(page.getByText('Ana Jiménez')).toBeVisible({ timeout: 20_000 })
      await expect(page.getByText('Esperando pago', { exact: true })).toBeVisible()
      await expect(page.getByText('Podés despacharlo cuando se confirme el pago.')).toBeVisible()
      await expect(page.getByRole('button', { name: 'Ya lo envié' })).toHaveCount(0)
      await expect(page.getByLabel(/guía/i)).toHaveCount(0)
      await expect(page.getByText('Por preparar')).toHaveCount(0)
    })
  }

  /** Mock de /billing/planes con el contrato actual: precioUsd (config que cobra ONVO) junto al precioMensual legado. */
  async function abrirCambiarPlan(page: Page, planes: Record<string, unknown>[]) {
    await page.route('**/api/**', async (route: Route) => {
      const path = new URL(route.request().url()).pathname
      if (path.includes('/tenant/info')) {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ success: true, data: { planNombre: 'EMPRENDEDOR', features: {} } }),
        })
        return
      }
      if (path.includes('/billing/planes')) {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ success: true, data: planes }),
        })
        return
      }
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: [] }),
      })
    })
    await page.addInitScript((auth) => {
      localStorage.setItem('hotclick-auth', JSON.stringify(auth))
      localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
        analytics: false,
        functional: true,
        timestamp: Date.now(),
      }))
      localStorage.setItem('hc-admin-tour-v4-done', '1')
      localStorage.setItem('hc-mm-v1-off', '1')
      localStorage.setItem('hc-mm-v1-welcome-done', '1')
    }, payloadAuth())
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/emprendedor/dinero-y-plan?tab=plan', { waitUntil: 'domcontentloaded' })
    await expect(page.getByText('Paso 1 de 3')).toBeVisible({ timeout: 20_000 })
    await expect(page.getByRole('heading', { name: 'Elegí tu plan' })).toBeVisible()
  }

  async function elegirPymeYContinuar(page: Page) {
    await expect(page.getByRole('button', { name: 'Mejorar a PYME' })).toBeVisible()
    await page.getByRole('button', { name: 'Mejorar a PYME' }).click()
    await page.getByRole('button', { name: 'Continuar' }).click()
    await expect(page.getByText('Paso 2 de 3')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Confirmá el cambio' })).toBeVisible()
  }

  test('cambiar plan: paso 1 elegir plan con mock API (USD)', async ({ page }) => {
    await abrirCambiarPlan(page, [
      { id: 1, nombre: 'EMPRENDEDOR', precioMensual: 0, precioUsd: 9, moneda: 'USD' },
      { id: 2, nombre: 'PYME', precioMensual: 9900, precioUsd: 24, moneda: 'USD' },
      { id: 3, nombre: 'NEGOCIO_PLUS', precioMensual: 24900, precioUsd: 49, moneda: 'USD' },
    ])
    await expect(page.getByText('US$9/mes').first()).toBeVisible()
    await expect(page.getByText('Precio de lista').first()).toBeVisible()
    await expect(page.getByText('US$49/mes').first()).toBeVisible()
    await elegirPymeYContinuar(page)
    // La mensualidad es la de ONVO en la moneda del backend (precioUsd + moneda), no los colones legados de precioMensual.
    await expect(page.getByText('US$24/mes').first()).toBeVisible()
    await expect(page.getByText(/₡\s?9\.900/)).toHaveCount(0)
  })

  test('cambiar plan: moneda CRC muestra la mensualidad en colones de la config', async ({ page }) => {
    await abrirCambiarPlan(page, [
      { id: 1, nombre: 'EMPRENDEDOR', precioMensual: 0, precioUsd: 5900, moneda: 'CRC' },
      { id: 2, nombre: 'PYME', precioMensual: 9900, precioUsd: 12900, moneda: 'CRC' },
      { id: 3, nombre: 'NEGOCIO_PLUS', precioMensual: 24900, precioUsd: 24900, moneda: 'CRC' },
    ])
    await expect(page.getByText('₡5.900/mes').first()).toBeVisible()
    await expect(page.getByText('₡24.900/mes').first()).toBeVisible()
    await elegirPymeYContinuar(page)
    await expect(page.getByText('₡12.900/mes').first()).toBeVisible()
    await expect(page.getByText(/US\$/)).toHaveCount(0)
  })

  test('cambiar plan: sin precioUsd no inventa monto ni muestra colones', async ({ page }) => {
    await abrirCambiarPlan(page, [
      { id: 1, nombre: 'EMPRENDEDOR', precioMensual: 0, moneda: 'CRC' },
      { id: 2, nombre: 'PYME', precioMensual: 9900, moneda: 'CRC' },
      { id: 3, nombre: 'NEGOCIO_PLUS', precioMensual: 24900, moneda: 'CRC' },
    ])
    await elegirPymeYContinuar(page)
    await expect(page.getByText('Mensualidad en colones').first()).toBeVisible()
    await expect(page.getByText(/₡\s?(9\.900|24\.900)/)).toHaveCount(0)
    await expect(page.getByText(/US\$(9|24|49)\/mes/)).toHaveCount(0)
    await expect(page.getByText('Precio de lista')).toHaveCount(0)
  })

  test('cambiar plan: moneda desconocida usa texto neutro y no inventa monto', async ({ page }) => {
    await abrirCambiarPlan(page, [
      { id: 1, nombre: 'EMPRENDEDOR', precioMensual: 0, precioUsd: 9, moneda: 'EUR' },
      { id: 2, nombre: 'PYME', precioMensual: 9900, precioUsd: 24, moneda: 'EUR' },
      { id: 3, nombre: 'NEGOCIO_PLUS', precioMensual: 24900, precioUsd: 49, moneda: 'EUR' },
    ])
    await elegirPymeYContinuar(page)
    await expect(page.getByText('Mensualidad del plan').first()).toBeVisible()
    await expect(page.getByText(/US\$|₡\s?\d|€/)).toHaveCount(0)
  })

  test('encargos: cotizar abre pasos de respuesta', async ({ page }) => {
    await page.route('**/api/**', async (route: Route) => {
      const path = new URL(route.request().url()).pathname
      if (path.includes('/tenant/info')) {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ success: true, data: { planNombre: 'EMPRENDEDOR', features: {} } }),
        })
        return
      }
      if (path.includes('/encargos')) {
        const payload = path.includes('kpis')
          ? { data: { pendientes: 1, pendientePago: 0, pagados: 0, ticketPromedioCotizado: 0 } }
          : {
              data: [{
                id: 7,
                productoNombre: 'Encargo test',
                nombreCliente: 'Ana',
                email: 'ana@test.com',
                telefono: '00000000',
                estado: 'PENDIENTE',
                notas: 'Quiero azul',
                modoPrecio: 'COTIZACION',
                tokenPublico: 'tok-test',
              }],
            }
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify(payload),
        })
        return
      }
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: [] }),
      })
    })
    await page.addInitScript((auth) => {
      localStorage.setItem('hotclick-auth', JSON.stringify(auth))
      localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
        analytics: false,
        functional: true,
        timestamp: Date.now(),
      }))
      localStorage.setItem('hc-admin-tour-v4-done', '1')
      localStorage.setItem('hc-mm-v1-off', '1')
      localStorage.setItem('hc-mm-v1-welcome-done', '1')
    }, payloadAuth())
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto('/emprendedor/encargos', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('button', { name: /Encargo test/i })).toBeVisible({ timeout: 20_000 })
    await page.getByRole('button', { name: /Encargo test/i }).click()
    await expect(page.getByRole('button', { name: 'Cotizar y aprobar' })).toBeVisible({ timeout: 15_000 })
    await page.getByRole('button', { name: 'Cotizar y aprobar' }).click()
    await expect(page.getByText('Paso 1 de 3')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Precio a cobrar' })).toBeVisible()
  })
})
