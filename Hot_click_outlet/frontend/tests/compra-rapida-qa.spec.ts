import { test, expect, type Page, type Route } from '@playwright/test'
import { mockApisAcc, sembrarCookies, sembrarSesion } from './helpers/accFixtures'

test.use(process.env.CI ? {} : { channel: 'chrome' })

/**
 * Los 9 casos del QA de la Fase B (VITE_FF_COMPRA_RAPIDA) y los hallazgos H-1 a H-5. API simulada: los POST de pago se
 * interceptan y nunca salen. Se corre con `E2E_FF_COMPRA_RAPIDA=true` y `=false`: apagada, nada debe cambiar.
 */
const ON = process.env.E2E_FF_COMPRA_RAPIDA === 'true'

const BASE = { stockActual: 8, precioVenta: 5000, empresaNombre: 'PRUEBA QA tienda', empresaSlug: 'prueba-qa', categoriaNombre: 'Accesorios', descripcion: 'PRUEBA QA', garantiaDias: 0 }
const PRODUCTOS: Record<string, Record<string, unknown>> = {
  1: { ...BASE, id: 1, nombreProducto: 'PRUEBA QA normal' },
  2: { ...BASE, id: 2, nombreProducto: 'PRUEBA QA tallas', talla: 'S,M,L' },
  3: { ...BASE, id: 3, nombreProducto: 'PRUEBA QA agotado', stockActual: 0 },
  4: { ...BASE, id: 4, nombreProducto: 'PRUEBA QA personalizado', esPersonalizado: true, modoPrecioPersonalizado: 'FIJO' },
  5: { ...BASE, id: 5, nombreProducto: 'PRUEBA QA cotizar', esPersonalizado: true, modoPrecioPersonalizado: 'COTIZACION', precioVenta: 0 },
  6: { ...BASE, id: 6, nombreProducto: 'PRUEBA QA de B', precioVenta: 3000 },
}
const ITEM = { id: 1, nombre: 'PRUEBA QA normal', precio: 5000, precioVenta: 5000, cantidad: 1, stock: 8 }
const PREVIO = { id: 9, nombre: 'PRUEBA QA cable previo', precio: 2000, cantidad: 1, stock: 5 }

const json = (r: Route, data: unknown, status = 200) =>
  r.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ success: status < 400, data }) })

type Pago = { ruta: string; cuerpo: Record<string, unknown> }

async function preparar(page: Page, { carrito = [] as unknown[], ancho = 390, alto = 844, idioma = 'es' } = {}) {
  const pagos: Pago[] = []
  await page.setViewportSize({ width: ancho, height: alto })
  await page.addInitScript(([items, lng]) => {
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, functional: true, timestamp: Date.now() }))
    localStorage.setItem('hc-promo-seen', String(Date.now()))
    if (lng !== 'es') localStorage.setItem('hotclick-ui', JSON.stringify({ state: { language: lng }, version: 0 }))
    if (items.length && !localStorage.getItem('hotclick-cart')) {
      localStorage.setItem('hotclick-cart', JSON.stringify({ state: { items, cartUpdatedAt: Date.now() }, version: 0 }))
    }
  }, [carrito, idioma] as const)
  await page.route('**/api/**', (route) => {
    const p = new URL(route.request().url()).pathname
    if (/\/(payments|sinpe)\//.test(p)) {
      pagos.push({ ruta: p, cuerpo: (route.request().postDataJSON() ?? {}) as Record<string, unknown> })
      return route.fulfill({ status: 409, contentType: 'application/json', body: JSON.stringify({ message: 'PRUEBA QA simulado' }) })
    }
    if (p.includes('/public/checkout-config')) return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ tarjetaOnvo: true }) })
    const m = /\/api\/productos\/(\d+)$/.exec(p)
    if (m) return PRODUCTOS[m[1]] ? json(route, PRODUCTOS[m[1]]) : json(route, null, 404)
    return json(route, [])
  })
  return pagos
}

const correo = (p: Page) => p.getByLabel('Correo', { exact: true })
const provincia = (p: Page) => p.getByLabel('Provincia')
const canton = (p: Page) => p.getByLabel('Cantón')
const senas = (p: Page) => p.getByLabel('Señas exactas')
const pagar = (p: Page) => p.getByRole('button', { name: /^Pagar ₡/ })
const autorizo = (p: Page) => p.getByRole('checkbox', { name: /Autorizo/ })
const comprar = (p: Page) => p.getByRole('button', { name: /^(Comprar ahora|Buy now|Comprar agora)/ }).filter({ visible: true })
const items = (p: Page) => p.evaluate(() =>
  (JSON.parse(localStorage.getItem('hotclick-cart') ?? '{"state":{"items":[]}}').state.items as { id: number; cantidad: number; precio: number }[])
    .map((i) => ({ id: i.id, cantidad: i.cantidad, precio: i.precio })))

async function llenarDatos(p: Page) {
  await correo(p).fill('prueba.qa@example.com')
  await p.getByLabel('Teléfono (WhatsApp)').fill('00000002')
  await p.getByLabel('Nombre completo').fill('PRUEBA QA Comprador')
}

async function elegirTarjeta(p: Page) {
  const r = p.getByRole('radio', { name: /^Tarjeta/ })
  await expect(r).toBeEnabled()
  await r.check({ force: true })
}

async function sesion(page: Page, id: number, nombre: string) {
  await page.evaluate(([i, n]) => {
    const b = (o: object) => btoa(JSON.stringify(o)).replace(/=/g, '')
    localStorage.setItem('hotclick-auth', JSON.stringify({
      version: 0,
      state: {
        token: `${b({ alg: 'HS256' })}.${b({ sub: String(i), exp: 4102444800 })}.x`, userId: i, userEmail: `qa${i}@example.com`,
        userName: n, userRole: 'USUARIO_FINAL', roles: ['USUARIO_FINAL'], permissions: [], correoVerificado: true,
      },
    }))
  }, [id, nombre] as const)
}

const linea = (id: number, nombre: string, cantidad = 1) => ({
  cantidad, nombreProducto: nombre, precioUnitarioMomento: 100, subtotalItem: 100, producto: { id, nombreProducto: nombre, empresaNombre: 'PRUEBA QA tienda' },
})
const PEDIDO = [{
  id: 1, numeroPedido: 'PQA-1', fechaPedido: '2026-12-01T10:00:00', estadoPedido: 'ENTREGADO', totalPedido: 500, metodoEnvio: 'ENVIO_NORMAL_GAM', costoEnvio: 0,
  items: [linea(1, 'PRUEBA QA normal', 20), linea(2, 'PRUEBA QA tallas'), linea(3, 'PRUEBA QA agotado'), linea(99, 'PRUEBA QA retirado')],
}]

async function prepararPedido(page: Page, caida = false) {
  await page.setViewportSize({ width: 390, height: 844 })
  await sembrarSesion(page)
  await mockApisAcc(page, { pedidos: PEDIDO })
  await page.route(/\/api\/productos\/\d+$/, (r) => {
    if (caida) return r.abort()
    const p = PRODUCTOS[/(\d+)$/.exec(new URL(r.request().url()).pathname)![1]]
    return p ? json(r, p) : json(r, null, 404)
  })
}

/** Botones visibles de la fila de compra cuyo texto se sale del botón, por ancho de ventana. */
async function cortados(page: Page, anchos: number[]): Promise<string[]> {
  const malos: string[] = []
  for (const w of anchos) {
    await page.setViewportSize({ width: w, height: 800 })
    const mal = await page.evaluate(async () => {
      await new Promise((ok) => requestAnimationFrame(() => requestAnimationFrame(ok)))
      const nombres = /^(Comprar ahora|Buy now|Comprar agora|Agregar al pedido|Add to order|Adicionar ao pedido)/
      const botones = Array.from(document.querySelectorAll('button')).filter((b) => b.offsetParent && nombres.test(b.textContent?.trim() ?? ''))
      if (botones.length === 0) return ['sin botones']
      return botones.filter((b) => {
        const caja = b.getBoundingClientRect()
        const rango = document.createRange()
        rango.selectNodeContents(b)
        const texto = rango.getBoundingClientRect()
        return texto.left < caja.left - 1 || texto.right > caja.right + 1 || caja.right > document.documentElement.clientWidth
      }).map((b) => b.textContent ?? '')
    })
    if (mal.length) malos.push(`${w}: ${mal.join(', ')}`)
  }
  return malos
}
const ANCHOS = [1024, 1060, 1100, 1140, 1180, 1200, 1220, 1228, 1235, 1240, 1280, 1366, 1440]

test.describe('compra rápida apagada: nada cambia', () => {
  test.skip(ON, 'solo con la bandera apagada')

  test('casos 1 y 2: ?paso=3 se limita y la provincia que falta no se marca', async ({ page }) => {
    const pagos = await preparar(page, { carrito: [ITEM] })
    await page.goto('/checkout?paso=3')
    await expect(page).toHaveURL(/paso=1/)
    await expect(provincia(page)).toHaveCount(0)
    await llenarDatos(page)
    await page.getByRole('button', { name: 'Continuar a entrega' }).click()
    await senas(page).fill('PRUEBA QA, casa 12')
    await page.getByRole('button', { name: 'Continuar al pago' }).click()
    await expect(page.getByText(/provincia/i).filter({ visible: true }).first()).toBeVisible()
    await expect(page.locator('select[aria-invalid="true"]')).toHaveCount(0)
    expect(pagos).toEqual([])
  })

  test('casos 1, 3, 4 y 5: el paso de pago no nombra productos ni mueve el foco al consentimiento', async ({ page }) => {
    const pagos = await preparar(page, { carrito: [{ ...ITEM, precio: 1, precioVenta: 1 }] })
    await page.goto('/checkout')
    await llenarDatos(page)
    await page.getByRole('button', { name: 'Continuar a entrega' }).click()
    await provincia(page).selectOption('San José')
    await canton(page).selectOption('Escazú')
    await senas(page).fill('PRUEBA QA, casa 12')
    await page.getByRole('button', { name: 'Continuar al pago' }).click()
    await elegirTarjeta(page)
    await expect(page.getByText(/Resumen · 1 producto/)).toBeVisible()
    await expect(page.getByText('PRUEBA QA normal')).toHaveCount(0)
    await expect(page.getByRole('checkbox', { name: /factura/i })).toBeVisible()
    await pagar(page).click()
    await expect(autorizo(page)).toHaveAttribute('aria-invalid', 'true')
    await expect(autorizo(page)).not.toBeFocused()
    expect(pagos).toEqual([])
    await autorizo(page).check()
    await pagar(page).click()
    await expect.poll(() => pagos.length).toBe(1)
    expect(pagos[0].cuerpo.items).toEqual([{ productoId: 1, cantidad: 1 }])
  })

  test('casos 5 a 8: ficha y pedidos sin botones nuevos', async ({ page }) => {
    await prepararPedido(page)
    await page.goto('/productos/1')
    await expect(page.getByRole('button', { name: /^Agregar/ }).filter({ visible: true }).first()).toBeVisible()
    await expect(page.getByRole('button', { name: /^Comprar ahora/ })).toHaveCount(0)
    await page.goto('/mis-pedidos?pedido=PQA-1')
    await expect(page.getByText('PRUEBA QA retirado').first()).toBeVisible()
    await expect(page.getByRole('button', { name: 'Volver a comprar' })).toHaveCount(0)
    await expect(page.getByRole('link', { name: 'Ver PRUEBA QA retirado' })).toHaveCount(0)
    await page.goto('/mis-pedidos?pedido=PQA-DE-B')
    await expect(page.getByText('No encontramos ese pedido en tu cuenta.')).toBeVisible()
  })

  test('H-1: la fila de compra de escritorio cabe', async ({ page }) => {
    await preparar(page, { ancho: 1024, alto: 800 })
    await page.goto('/productos/1')
    await expect(page.getByRole('button', { name: 'Agregar al pedido' }).filter({ visible: true })).toBeVisible()
    expect(await cortados(page, ANCHOS)).toEqual([])
  })
})

test('caso 9 (H-4): al cerrar sesión el carrito de A no le queda a B', async ({ page }) => {
  await preparar(page, { ancho: 1280, alto: 800 })
  await sembrarCookies(page)
  await page.goto('/productos/1')
  await sesion(page, 7, 'PRUEBA QA A')
  await page.reload()
  await page.getByRole('button', { name: 'Agregar al pedido' }).filter({ visible: true }).click()
  await expect.poll(async () => (await items(page)).length).toBe(1)
  await page.goto('/logout')
  await expect.poll(() => page.evaluate(() => JSON.parse(localStorage.getItem('hotclick-auth') ?? '{}').state?.token ?? null)).toBeNull()
  expect(await items(page)).toEqual([])
  await sesion(page, 8, 'PRUEBA QA B')
  await page.goto('/productos/6')
  if (ON) {
    await comprar(page).click()
    await expect(page).toHaveURL(/checkout/)
  } else {
    await page.getByRole('button', { name: 'Agregar al pedido' }).filter({ visible: true }).click()
  }
  await expect.poll(async () => (await items(page)).map((i) => i.id)).toEqual([6])
})

test.describe('compra rápida encendida', () => {
  test.skip(!ON, 'solo con la bandera encendida')

  test('caso 1 (H-3): «Pagar» vacío lleva al consentimiento y luego al primer campo, sin pagar', async ({ page }) => {
    const pagos = await preparar(page, { carrito: [ITEM] })
    await page.goto('/checkout')
    await expect(pagar(page)).toBeEnabled()
    await pagar(page).click()
    await expect(autorizo(page)).toHaveAttribute('aria-invalid', 'true')
    await expect(autorizo(page)).toBeFocused()
    // El pie fijo no lo tapa: se compara con su borde superior, no solo con la ventana.
    await expect.poll(() => page.locator('#consentimiento-error').evaluate((e) => {
      const r = e.getBoundingClientRect()
      const pie = Array.from(document.querySelectorAll('button')).find((b) => b.textContent?.startsWith('Pagar ₡'))!.closest('.sticky')!
      return r.top >= 0 && r.bottom <= pie.getBoundingClientRect().top
    })).toBe(true)
    await autorizo(page).check()
    await pagar(page).click()
    await expect(correo(page)).toBeFocused()
    await expect(correo(page)).toHaveAttribute('aria-invalid', 'true')
    expect(pagos).toEqual([])
  })

  test('caso 1 (H-2): sin provincia, y luego sin cantón, el selector se marca y recibe el foco', async ({ page }) => {
    const pagos = await preparar(page, { carrito: [ITEM] })
    await page.goto('/checkout')
    await llenarDatos(page)
    await elegirTarjeta(page)
    await autorizo(page).check()
    await pagar(page).click() // faltan provincia y señas: va a la primera
    await expect(provincia(page)).toBeFocused()
    await senas(page).fill('PRUEBA QA, casa 12')
    await pagar(page).click() // solo falta la provincia
    await expect(provincia(page)).toBeFocused()
    await expect(provincia(page)).toHaveAttribute('aria-invalid', 'true')
    await expect(provincia(page)).toBeInViewport()
    await provincia(page).selectOption('San José')
    await expect(provincia(page)).not.toHaveAttribute('aria-invalid', 'true')
    await pagar(page).click()
    await expect(canton(page)).toBeFocused()
    await expect(canton(page)).toHaveAttribute('aria-invalid', 'true')
    expect(pagos).toEqual([])
    await canton(page).selectOption('Escazú')
    await pagar(page).click()
    await expect.poll(() => pagos.length).toBe(1)
  })

  test('caso 2: ?paso=3 muestra todo y sigue validando', async ({ page }) => {
    const pagos = await preparar(page, { carrito: [ITEM] })
    await page.goto('/checkout?paso=3')
    for (const campo of [provincia(page), senas(page), correo(page)]) await expect(campo).toBeVisible()
    await elegirTarjeta(page)
    await autorizo(page).check()
    await pagar(page).click()
    await expect(correo(page)).toBeFocused()
    expect(pagos).toEqual([])
  })

  for (const factura of [true, false]) {
    test(`casos 3 y 4: factura=${factura} y precio local adulterado`, async ({ page }) => {
      const pagos = await preparar(page, { carrito: [{ ...ITEM, precio: 1, precioVenta: 1, precioUnitarioOverride: 1 }] })
      await page.goto('/checkout')
      const casilla = page.getByRole('checkbox', { name: /factura/i })
      await expect(casilla).toBeVisible()
      await llenarDatos(page)
      await provincia(page).selectOption('San José')
      await canton(page).selectOption('Escazú')
      await senas(page).fill('PRUEBA QA, casa 12')
      await elegirTarjeta(page)
      if (factura) await casilla.check()
      await autorizo(page).check()
      await pagar(page).click()
      await expect.poll(() => pagos.length).toBe(1)
      const cuerpo = JSON.stringify(pagos[0].cuerpo)
      expect(pagos[0].cuerpo.items).toEqual([{ productoId: 1, cantidad: 1 }])
      expect(cuerpo).not.toMatch(/"(precio|total|monto)/i)
      expect(/factura[^,]*:true/i.test(cuerpo)).toBe(factura)
    })
  }

  test('caso 5: talla sin elegir, agotado, personalizado, a cotizar y doble toque', async ({ page }) => {
    await preparar(page)
    await page.goto('/productos/2')
    await comprar(page).click()
    await expect(page.getByText(/Elegí tu talla/)).toBeVisible()
    await expect(page).toHaveURL(/productos\/2/)
    expect(await items(page)).toEqual([])
    for (const id of [3, 4, 5]) {
      await page.goto(`/productos/${id}`)
      await expect(page.getByText(/PRUEBA QA (agotado|personalizado|cotizar)/).filter({ visible: true }).first()).toBeVisible()
      await expect(page.getByRole('button', { name: /^Comprar ahora/ })).toHaveCount(0)
    }
    await page.goto('/productos/1')
    await comprar(page).dblclick()
    await expect(page).toHaveURL(/checkout/)
    expect(await items(page)).toEqual([{ id: 1, cantidad: 1, precio: 5000 }])
  })

  for (const ancho of [390, 1280]) {
    test(`caso 5 (H-5): con carrito previo el resumen nombra todo, ${ancho} px`, async ({ page }) => {
      await preparar(page, { carrito: [PREVIO], ancho })
      await page.goto('/productos/1')
      await comprar(page).click()
      await expect(page).toHaveURL(/checkout/)
      await expect(page.getByText(/Ya tenías 1 en tu pedido/)).toBeVisible()
      await expect(page.getByText('1 × PRUEBA QA cable previo')).toBeVisible()
      await expect(page.getByText('1 × PRUEBA QA normal')).toBeVisible()
    })
  }

  test('caso 6: volver a comprar solo lleva lo vigente, con precio y stock de hoy', async ({ page }) => {
    await prepararPedido(page)
    await page.goto('/mis-pedidos?pedido=PQA-1')
    await page.getByRole('button', { name: 'Volver a comprar' }).click()
    await expect(page).toHaveURL(/carrito/)
    expect(await items(page)).toEqual([{ id: 1, cantidad: 8, precio: 5000 }])
    await expect(page.getByText(/No agregamos: PRUEBA QA tallas, PRUEBA QA agotado, PRUEBA QA retirado/)).toBeVisible()
  })

  test('caso 6: sin red avisa y no navega', async ({ page }) => {
    await prepararPedido(page, true)
    await page.goto('/mis-pedidos?pedido=PQA-1')
    await page.getByRole('button', { name: 'Volver a comprar' }).click()
    await expect(page.getByText(/No pudimos revisar la disponibilidad/)).toBeVisible()
    await expect(page).toHaveURL(/mis-pedidos/)
    expect(await items(page)).toEqual([])
  })

  test('caso 7: un pedido ajeno no se encuentra ni se puede recomprar', async ({ page }) => {
    await prepararPedido(page)
    const pedidas: string[] = []
    page.on('request', (r) => { if (r.url().includes('/api/pedidos/')) pedidas.push(new URL(r.url()).pathname) })
    await page.goto('/mis-pedidos?pedido=PQA-DE-B')
    await expect(page.getByText('No encontramos ese pedido en tu cuenta.')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Volver a comprar' })).toHaveCount(0)
    expect(pedidas.every((u) => u.includes('/usuario/7'))).toBe(true)
  })

  test('caso 8: el enlace a un producto retirado no muestra datos del negocio', async ({ page }) => {
    await prepararPedido(page)
    await page.goto('/mis-pedidos?pedido=PQA-1')
    await page.getByRole('link', { name: 'Ver PRUEBA QA retirado' }).click()
    await expect(page).toHaveURL(/productos\/99/)
    await expect(page.getByText(/no encontrado/i).first()).toBeVisible()
    await expect(page.getByText('PRUEBA QA tienda')).toHaveCount(0)
    await expect(page.getByRole('button', { name: /^Comprar ahora/ })).toHaveCount(0)
  })

  for (const idioma of ['es', 'en', 'pt']) {
    test(`H-1: «Comprar ahora» y «Agregar» caben de 1024 a 1440 px (${idioma})`, async ({ page }) => {
      await preparar(page, { ancho: 1024, alto: 800, idioma })
      await page.goto('/productos/1')
      await expect(comprar(page)).toBeVisible()
      await expect(comprar(page)).toHaveText({ es: 'Comprar ahora', en: 'Buy now', pt: 'Comprar agora' }[idioma]!)
      expect(await cortados(page, ANCHOS)).toEqual([])
      if (idioma !== 'es') return
      // Con ancho de sobra las dos acciones siguen en una sola fila, como en el diseño.
      await page.setViewportSize({ width: 1280, height: 800 })
      const agregar = page.getByRole('button', { name: 'Agregar al pedido' }).filter({ visible: true })
      const [a, b] = [await comprar(page).boundingBox(), await agregar.boundingBox()]
      expect(Math.abs(a!.y + a!.height / 2 - (b!.y + b!.height / 2))).toBeLessThan(3)
    })
  }
})
