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
      refreshToken: null, userId: 1, userEmail: `${rol.toLowerCase()}@hotclick.test`, userRole: rol, userName: rol,
      empresaId: rol === 'USUARIO_FINAL' ? null : 1, empresaSlug: 'demo', empresaNombre: 'Demo', permissions: [], roles: [rol],
    },
    version: 0,
  }
}

const PEDIDO = {
  id: 9, numeroPedido: 'ORD-1001', estadoPedido: 'ENTREGADO', fechaPedido: '2027-03-08T12:00:00', totalPedido: 10000,
  metodoEnvio: 'RETIRO_EN_TIENDA', items: [{ cantidad: 1, nombreProducto: 'Mouse', precioUnitarioMomento: 10000 }],
}

async function sesion(page: Page, rol: string, respuesta: (ruta: string, metodo: string) => unknown) {
  await page.route('**/api/**', async (route) => {
    const u = new URL(route.request().url())
    await route.fulfill({ status: 200, contentType: 'application/json',
      body: JSON.stringify({ success: true, data: respuesta(u.pathname, route.request().method()) }) })
  })
  await page.addInitScript((a) => localStorage.setItem('hotclick-auth', JSON.stringify(a)), auth(rol))
}

test.describe('Factura electrónica por pedido', () => {
  test('el comprador pide la factura de un pedido entregado con sus datos mínimos', async ({ page }) => {
    let pedido: Record<string, unknown> | null = null
    await sesion(page, 'USUARIO_FINAL', (ruta, metodo) => {
      if (ruta.endsWith('/pedidos/9/factura') && metodo === 'POST') { pedido = { estado: 'SOLICITADA' }; return pedido }
      if (ruta.endsWith('/pedidos/9/factura')) return { disponible: true, puedePedir: pedido == null, motivo: null, hasta: '2027-03-12T23:59:59', estado: pedido ? 'SOLICITADA' : null }
      if (ruta.endsWith('/pedidos/9')) return PEDIDO
      if (ruta.endsWith('/pedidos/9/compra')) return [PEDIDO]
      return []
    })
    await page.goto('/mis-pedidos/9', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: /Pedir factura electrónica/ }).click()
    await page.getByRole('button', { name: 'Solicitar factura' }).click()
    await expect(page.getByText('Revisá la cédula (9 a 12 números).')).toBeVisible()
    await page.getByLabel('Cédula').fill('1-0234-0567')
    await page.getByLabel('Nombre completo').fill('Ana Pérez')
    await page.getByLabel('Correo para recibir la factura').fill('ana@example.com')
    await page.getByRole('button', { name: 'Solicitar factura' }).click()
    await expect(page.getByText(/Pediste la factura electrónica/)).toBeVisible()
  })

  test('con la regla apagada el comprador no ve el botón', async ({ page }) => {
    await sesion(page, 'USUARIO_FINAL', (ruta) => {
      if (ruta.endsWith('/pedidos/9/factura')) return { disponible: false, puedePedir: false, motivo: 'NO_DISPONIBLE', hasta: null, estado: null }
      if (ruta.endsWith('/pedidos/9')) return PEDIDO
      if (ruta.endsWith('/pedidos/9/compra')) return [PEDIDO]
      return []
    })
    await page.goto('/mis-pedidos/9', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: /Pedido ORD-1001/ })).toBeVisible()
    await expect(page.getByRole('button', { name: /Pedir factura electrónica/ })).toHaveCount(0)
  })

  test('la plataforma ve los suspendidos y puede marcar «contactado»', async ({ page }) => {
    let contactado = false
    await sesion(page, 'ADMIN', (ruta, metodo) => {
      if (ruta.includes('/admin/factura-obligaciones/5/contactado') && metodo === 'PUT') { contactado = true; return { id: 5, contactado: true } }
      if (ruta.endsWith('/admin/factura-obligaciones')) {
        return {
          activo: true, conteos: { SUSPENDIDA: 1 }, recargoPorCobrarCrc: 1300, recargoCobradoCrc: 0, aContactar: 1, atascadas: [],
          obligaciones: [],
          suspendidos: [{ id: 5, empresaId: 3, pedidoId: 9, numeroPedido: 'ORD-1001', estado: 'SUSPENDIDA', modalidad: 'NEGOCIO',
            solicitadaEn: '2027-03-11T10:00:00', fechaLimite: '2027-03-26T10:00:00', recargoCrc: 1300, suspendidaEn: '2027-04-05T06:10:00',
            aContactarEn: '2027-04-15T06:10:00', contactado, contactoNota: null, enlaceIntentos: 1, enlaceUltimoError: null,
            diasSuspendido: 10, negocio: 'Tienda Demo', correo: 'demo@tienda.test', telefono: '88888888' }],
        }
      }
      return { contenido: [], pagina: 0, totalPaginas: 0, total: 0 }
    })
    await page.goto('/plataforma/facturas-negocios', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: /Negocios suspendidos por factura/ })).toBeVisible()
    await expect(page.getByText('Tienda Demo')).toBeVisible()
    await page.getByLabel('Nota de contacto ORD-1001').fill('Llamado, va a pagar')
    await page.getByRole('button', { name: 'Contactado' }).click()
    await expect.poll(() => contactado).toBe(true)
  })

  test('el negocio suspendido ve por qué y cómo reactivar', async ({ page }) => {
    await sesion(page, 'EMPRENDEDOR', (ruta) => {
      if (ruta.endsWith('/empresa/factura-pedidos')) {
        return { activo: true, suspendido: true, obligaciones: [{ id: 5, numeroPedido: 'ORD-1001', estado: 'SUSPENDIDA', modalidad: 'NEGOCIO',
          solicitadaEn: '2027-03-11T10:00:00', fechaLimite: '2027-03-26T10:00:00', diasRestantes: 0, recargoCrc: 1300, puedeSubirXml: true,
          tieneXml: false, enlaceUrl: 'https://pago.example/test', enlaceMontoCrc: 1300 }] }
      }
      return []
    })
    await page.goto('/emprendedor/opciones/cobro?tab=pedidos', { waitUntil: 'domcontentloaded' })
    await expect(page.getByText(/Tu tienda y tu caja están en pausa/).first()).toBeVisible()
    await expect(page.getByRole('link', { name: /Pagar/ })).toBeVisible()
    await expect(page.getByRole('button', { name: 'Subir XML de la factura' })).toBeVisible()
  })
})
