import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })
test.use({ viewport: { width: 390, height: 844 } })

/* Datos simulados: nombres y teléfonos ficticios. Toda la API se intercepta: no hay backend. */
const CAPTURAS = process.env.CAPTURAS_DIR

function jwtSinFirmar(claims: Record<string, unknown>) {
  const enc = (obj: unknown) => Buffer.from(JSON.stringify(obj)).toString('base64')
  return `${enc({ alg: 'none', typ: 'JWT' })}.${enc(claims)}.x`
}

const RUTA_PUBLICA = {
  repartidor: 'Repartidor Prueba',
  fecha: '2026-12-14',
  paradas: [
    {
      pedidoId: 11, numeroPedido: 'HC-1011', orden: 1, resultado: 'PENDIENTE',
      comprador: { nombre: 'Cliente Uno', telefono: '8000-0001' },
      direccion: { texto: 'San José, Barrio Ficticio, casa 1', referencias: 'Portón verde' },
      negocio: { nombre: 'Tienda Demo', telefono: '8000-0100', direccionRecogida: 'Heredia centro, local 2' },
      cobrarEfectivo: 15500,
    },
    {
      pedidoId: 12, numeroPedido: 'HC-1012', orden: 2, resultado: 'ENTREGADO',
      comprador: { nombre: 'Cliente Dos', telefono: '8000-0002' },
      direccion: { texto: 'Alajuela, Calle Falsa 123', referencias: null },
      negocio: { nombre: 'Tienda Demo', telefono: '8000-0100', direccionRecogida: 'Heredia centro, local 2' },
      cobrarEfectivo: 0,
    },
  ],
}

async function mockPublica(page: Page, entregados: unknown[]) {
  await page.route('**/api/**', async (route) => {
    const req = route.request()
    const url = req.url()
    if (url.includes('/api/repartidor/token-malo')) {
      await route.fulfill({ status: 404, contentType: 'application/json', body: '{}' })
      return
    }
    if (url.includes('/entregado') && req.method() === 'POST') {
      entregados.push(req.postDataJSON())
      await route.fulfill({ status: 200, contentType: 'application/json', body: '{}' })
      return
    }
    if (url.includes('/api/repartidor/')) {
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(RUTA_PUBLICA) })
      return
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [] }) })
  })
}

test('repartidor: ve sus paradas y reporta efectivo al entregar', async ({ page }) => {
  const entregados: unknown[] = []
  await mockPublica(page, entregados)
  await page.goto('/repartidor/token-prueba')
  await expect(page.getByText('Pedido #HC-1011')).toBeVisible()
  await expect(page.getByText('Cobrar en efectivo')).toBeVisible()
  await expect(page.getByText('Ya está pagado: no cobres nada')).toBeVisible()
  if (CAPTURAS) await page.screenshot({ path: `${CAPTURAS}/repartidor-390.png`, fullPage: true })

  await page.getByRole('button', { name: 'Entregado' }).click()
  await page.getByRole('button', { name: 'Confirmar' }).click()
  await expect(page.getByRole('alert')).toBeVisible()
  await page.getByLabel('Efectivo recibido (₡)').fill('15500')
  if (CAPTURAS) await page.screenshot({ path: `${CAPTURAS}/repartidor-entregar-390.png`, fullPage: true })
  await page.getByRole('button', { name: 'Confirmar' }).click()
  await expect.poll(() => entregados.length).toBe(1)
  expect(entregados[0]).toEqual({ efectivoRecibido: 15500 })
})

test('repartidor: enlace inválido muestra aviso genérico', async ({ page }) => {
  await mockPublica(page, [])
  await page.goto('/repartidor/token-malo')
  await expect(page.getByText('Este enlace no está disponible')).toBeVisible()
})

test('admin: crea ruta con pedidos de Envío Normal y ve el enlace', async ({ page }) => {
  const creadas: unknown[] = []
  await page.addInitScript((token) => {
    localStorage.setItem('hotclick-auth', JSON.stringify({
      state: { token, userId: 1, userEmail: 'admin@hotclick.test', userRole: 'ADMIN', userName: 'Admin', empresaId: null, permissions: [], roles: ['ADMIN'] },
      version: 0,
    }))
  }, jwtSinFirmar({ exp: Math.floor(Date.now() / 1000) + 3600, rol: 'ADMIN' }))
  await page.route('**/api/**', async (route) => {
    const req = route.request()
    const url = req.url()
    const ok = (data: unknown) => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
    if (url.endsWith('/api/pedidos')) {
      await ok([
        { id: 21, numeroPedido: 'HC-2021', estado: 'PENDIENTE', metodoEnvio: 'ENVIO_NORMAL', nombreCliente: 'Cliente Tres', total: 12000 },
        { id: 22, numeroPedido: 'HC-2022', estado: 'PAGADO', metodoEnvio: 'DOMICILIO', nombreCliente: 'Cliente Cuatro', total: 8000 },
        { id: 23, numeroPedido: 'HC-2023', estado: 'PENDIENTE', metodoEnvio: 'RETIRO_TIENDA', nombreCliente: 'No debe salir', total: 5000 },
      ])
      return
    }
    if (url.endsWith('/api/admin/rutas') && req.method() === 'POST') {
      creadas.push(req.postDataJSON())
      await ok({ id: 5, url: 'https://hotclick.lat/repartidor/abc', whatsappUrl: 'https://wa.me/50680000003?text=ruta' })
      return
    }
    if (url.endsWith('/api/admin/rutas')) {
      await ok([{
        id: 4, nombreRepartidor: 'Repartidor Ayer', telefonoWhatsapp: '8000-0004', estado: 'ACTIVA',
        expiraEn: new Date(Date.now() + 3600_000).toISOString(),
        paradas: [
          { pedidoId: 11, numeroPedido: 'HC-1011', orden: 1, resultado: 'ENTREGADO', efectivoReportado: 15500 },
          { pedidoId: 12, numeroPedido: 'HC-1012', orden: 2, resultado: 'NO_ENTREGADO', motivo: 'No había nadie' },
        ],
      }])
      return
    }
    await ok([])
  })

  await page.goto('/plataforma/rutas')
  await expect(page.getByRole('heading', { name: 'Rutas de reparto' })).toBeVisible()
  await expect(page.getByText('No debe salir')).toHaveCount(0)
  await page.getByLabel('Nombre del repartidor').fill('Repartidor Prueba')
  await page.getByLabel('WhatsApp del repartidor').fill('8000-0003')
  await page.getByText('#HC-2021').click()
  await page.getByText('#HC-2022').click()
  await page.getByRole('button', { name: 'Crear ruta' }).click()
  await expect(page.getByText('https://hotclick.lat/repartidor/abc')).toBeVisible()
  await expect(page.getByRole('link', { name: 'Enviar por WhatsApp' })).toHaveAttribute('href', /wa\.me/)
  expect(creadas[0]).toEqual({ nombreRepartidor: 'Repartidor Prueba', telefonoWhatsapp: '8000-0003', pedidoIds: [21, 22] })
  if (CAPTURAS) await page.screenshot({ path: `${CAPTURAS}/admin-rutas-390.png`, fullPage: true })
})
