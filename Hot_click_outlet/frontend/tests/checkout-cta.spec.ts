import { test, expect, type Page } from '@playwright/test'

test.use(process.env.CI ? {} : { channel: 'chrome' })

async function mockApis(page: Page) {
  await page.route('**/api/**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ success: true, data: [] }),
    })
  })
}

/** /public/checkout-config con la forma que lee el cliente (sin envelope); el resto de /api/** responde vacío. */
async function mockApisConConfig(page: Page, config: Record<string, unknown>) {
  await page.route('**/api/**', async (route) => {
    const body = route.request().url().includes('/public/checkout-config')
      ? config
      : { success: true, data: [] }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(body) })
  })
}

/** Consentimiento de datos (hay otro checkbox: factura electrónica, no es el de consentimiento). */
function consentimiento(page: Page) {
  return page.getByRole('checkbox', { name: /Autorizo el tratamiento/ })
}

async function seedPedido(page: Page) {
  await page.addInitScript(() => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({
      analytics: false,
      functional: true,
      timestamp: Date.now(),
    }))
    localStorage.setItem('hc-promo-seen', String(Date.now()))
    localStorage.setItem('hotclick-cart', JSON.stringify({
      state: {
        items: [{ id: 1, nombre: 'Mouse', precio: 5000, cantidad: 1, stock: 4 }],
        cartUpdatedAt: Date.now(),
      },
      version: 0,
    }))
  })
}

/** Pasos 1 y 2 del checkout móvil (Figma 28:1083 y 29:1248) hasta llegar al pago. */
async function llegarAlPago(page: Page) {
  await page.getByLabel('Correo', { exact: true }).fill('ana@example.com')
  await page.getByLabel('Teléfono (WhatsApp)').fill('00000002')
  await page.getByLabel('Nombre completo').fill('Ana Pérez')
  await page.getByRole('button', { name: 'Continuar a entrega' }).click()
  await page.getByLabel('Provincia').selectOption('San José')
  await page.getByLabel('Cantón').selectOption('Escazú')
  await page.getByLabel('Señas exactas').fill('Barrio Escalante, casa 12')
  await page.getByRole('button', { name: 'Continuar al pago' }).click()
  await expect(page.getByRole('heading', { name: '¿Cómo querés pagar?' })).toBeVisible()
}

test.describe('Checkout en tres pasos (Figma 28:1083, 29:1248, 29:1344)', () => {
  test.beforeEach(async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 })
  })

  test('los datos se validan antes de pasar a la entrega', async ({ page }) => {
    await mockApis(page)
    await seedPedido(page)
    await page.goto('/checkout', { waitUntil: 'domcontentloaded' })

    await expect(page.getByText('Compra segura')).toBeVisible()
    await expect(page.getByRole('heading', { name: '¿A quién le enviamos la confirmación?' })).toBeVisible()
    await page.getByRole('button', { name: 'Continuar a entrega' }).click()
    await expect(page.getByRole('heading', { name: '¿A quién le enviamos la confirmación?' })).toBeVisible()
    await expect(page.getByRole('alert').first()).toBeVisible()
  })

  test('pago real primero: SINPE y tarjeta por la pasarela; sin pago exprés falso', async ({ page }) => {
    // Fail-closed: sin tarjetaOnvo / sinpeManual el UI muestra «Próximamente»; aquí se publica ONVO.
    await mockApisConConfig(page, { tarjetaOnvo: true })
    await seedPedido(page)
    await page.goto('/checkout', { waitUntil: 'domcontentloaded' })
    await llegarAlPago(page)

    await expect(page.getByText('SINPE Móvil').first()).toBeVisible()
    // P-01: SINPE y tarjeta van por la pasarela (ONVO); el efectivo depende de la config del negocio.
    await expect(page.getByRole('radio', { name: /^Tarjeta/ })).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Pago exprés' })).toHaveCount(0)
    await expect(page.getByText('Apple Pay')).toHaveCount(0)
    await expect(page.getByText('Google Pay')).toHaveCount(0)
    await expect(page.getByRole('button', { name: /^Pagar ₡/ })).toBeVisible()
    await expect(page.getByText('📱')).toHaveCount(0)
    await expect(page.getByText('💵')).toHaveCount(0)
  })

  test('el envío internacional es un atajo a WhatsApp y la encomienda se ofrece', async ({ page }) => {
    await mockApis(page)
    await seedPedido(page)
    await page.goto('/checkout', { waitUntil: 'domcontentloaded' })
    await page.getByLabel('Correo', { exact: true }).fill('ana@example.com')
    await page.getByLabel('Teléfono (WhatsApp)').fill('00000002')
    await page.getByLabel('Nombre completo').fill('Ana Pérez')
    await page.getByRole('button', { name: 'Continuar a entrega' }).click()

    const internacional = page.getByRole('link', { name: 'Consultar envío internacional por WhatsApp' })
    await expect(internacional).toBeVisible()
    await expect(internacional).toHaveAttribute('href', /wa\.me\/00000000000/)
    await expect(page.getByText('Encomienda', { exact: true })).toBeVisible()
    await expect(page.getByText('✈️')).toHaveCount(0)
  })

  test('sin aceptar el tratamiento de datos no se inicia el pago', async ({ page }) => {
    let pagos = 0
    await page.route('**/api/**', async (route) => {
      if (route.request().url().includes('/payments/')) pagos += 1
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [] }) })
    })
    await seedPedido(page)
    await page.goto('/checkout', { waitUntil: 'domcontentloaded' })
    await llegarAlPago(page)
    await page.getByRole('button', { name: /^Pagar ₡/ }).click()
    expect(pagos).toBe(0)
    await expect(page).toHaveURL(/\/checkout/)
  })

  test('si el pago falla, reintentar es el CTA; WhatsApp es atajo', async ({ page }) => {
    await page.route('**/api/**', async (route) => {
      const url = route.request().url()
      if (url.includes('/public/checkout-config')) {
        // Tarjeta por ONVO habilitada para que el reintento se pruebe sobre la pasarela.
        await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ tarjetaOnvo: true }) })
        return
      }
      if (url.includes('/payments/guest-checkout')) {
        await route.fulfill({
          status: 400,
          contentType: 'application/json',
          body: JSON.stringify({ message: 'No se pudo iniciar el pago. Intenta de nuevo.' }),
        })
        return
      }
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ success: true, data: [] }),
      })
    })
    await seedPedido(page)
    await page.goto('/checkout', { waitUntil: 'domcontentloaded' })
    await llegarAlPago(page)

    await page.getByRole('radio', { name: /^Tarjeta/ }).click()
    await consentimiento(page).check()
    await page.getByRole('button', { name: /^Pagar ₡/ }).click()

    const alerta = page.getByRole('alert')
    await expect(alerta).toBeVisible()
    await expect(alerta.getByText('Error al procesar el pago')).toBeVisible()

    const reintentar = alerta.getByRole('button', { name: /Intentar de nuevo/ })
    await expect(reintentar).toBeVisible()
    // Botón primario del manual de marca (rojo de Figma), ya no la clase vieja hc-btn-primary.
    await expect(reintentar).toHaveClass(/bg-hc-primary-boton/)
    await expect(alerta.getByRole('link', { name: 'Consultar por WhatsApp' })).toHaveAttribute('href', /consulto/)
    await expect(alerta.getByRole('link', { name: 'Pedir por WhatsApp' })).toHaveCount(0)
  })

  test('checkout vacío: seguir comprando es el CTA primario', async ({ page }) => {
    await mockApis(page)
    await page.goto('/checkout', { waitUntil: 'domcontentloaded' })

    const seguir = page.getByRole('link', { name: 'Seguir comprando' })
    await expect(seguir).toBeVisible()
    await expect(seguir).toHaveClass(/bg-hc-primary-boton/)
    await seguir.click()
    // /productos sin filtros redirige a /categorias desde las páginas por categoría.
    await expect(page).toHaveURL(/\/(productos|categorias)/)
  })

  test('SINPE por ONVO: se registra el pedido sin subir comprobante (confirmación manual retirada)', async ({ page }) => {
    const llamadas: string[] = []
    const capturado: { cuerpo: Record<string, unknown> | null } = { cuerpo: null }
    await page.route('**/api/**', async (route) => {
      const url = route.request().url()
      llamadas.push(`${route.request().method()} ${new URL(url).pathname}`)
      if (url.includes('/public/checkout-config')) {
        await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ sinpeManual: true, sinpeDestino: '0000-0006' }) })
        return
      }
      // P-01: /sinpe/guest-checkout crea el intent ONVO; el destino y el monto salen del servidor.
      if (url.includes('/sinpe/guest-checkout')) {
        capturado.cuerpo = route.request().postDataJSON() as Record<string, unknown>
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ success: true, data: { proveedor: 'SINPE', numeroPedido: 'ORD-TEST-1', total: 5000, sinpeDestino: '0000-0006', redirectUrl: null } }),
        })
        return
      }
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: [] }) })
    })
    await seedPedido(page)
    await page.goto('/checkout', { waitUntil: 'domcontentloaded' })
    await llegarAlPago(page)

    await expect(page.locator('input[type=file]')).toHaveCount(0)
    // Flujo SINPE manual: identificación (tipo 0, física nacional) y número SINPE del comprador (datos ficticios).
    await page.getByLabel('Identificación', { exact: true }).fill('01-0000-0000')
    await page.getByLabel('Tu número SINPE Móvil').fill('00000003')
    await consentimiento(page).check()
    await page.getByRole('button', { name: /^Pagar ₡/ }).click()

    await expect.poll(() => capturado.cuerpo).not.toBeNull()
    expect(llamadas.some((l) => l.includes('/comprobante'))).toBe(false)
    await expect(page.getByText('0000-0006').first()).toBeVisible()
    // B17: la dirección viaja aparte para que el pedido la guarde y el correo diga «Enviamos a …».
    expect(String(capturado.cuerpo?.direccionEntrega)).toContain('Barrio Escalante, casa 12')
    expect(String(capturado.cuerpo?.direccionEntrega)).toContain('Escazú')
  })

  test('R3: el paso vive en ?paso= y no se puede saltar con un enlace o al recargar', async ({ page }) => {
    await mockApis(page)
    await seedPedido(page)
    await page.goto('/checkout?paso=3', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: '¿A quién le enviamos la confirmación?' })).toBeVisible()
    await expect(page).toHaveURL(/[?&]paso=1\b/)

    await page.getByLabel('Correo', { exact: true }).fill('ana@example.com')
    await page.getByLabel('Teléfono (WhatsApp)').fill('00000002')
    await page.getByLabel('Nombre completo').fill('Ana Pérez')
    await page.getByRole('button', { name: 'Continuar a entrega' }).click()
    await expect(page).toHaveURL(/[?&]paso=2\b/)
    await expect(page.getByLabel('Señas exactas')).toBeVisible()

    // Atrás y adelante del navegador recorren los pasos.
    await page.goBack()
    await expect(page).toHaveURL(/[?&]paso=1\b/)
    await expect(page.getByRole('heading', { name: '¿A quién le enviamos la confirmación?' })).toBeVisible()
    await page.goForward()
    await expect(page).toHaveURL(/[?&]paso=2\b/)

    // Sin dirección, ?paso=3 se queda en la entrega.
    await page.evaluate(() => {
      const url = new URL(globalThis.location.href)
      url.searchParams.set('paso', '3')
      globalThis.history.pushState({}, '', url)
      globalThis.dispatchEvent(new PopStateEvent('popstate'))
    })
    await expect(page).toHaveURL(/[?&]paso=2\b/)
    await expect(page.getByLabel('Señas exactas')).toBeVisible()
  })
})
