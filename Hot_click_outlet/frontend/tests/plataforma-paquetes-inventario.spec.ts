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

type Linea = { id: number; nombre: string; barcode?: string; marcaTexto?: string; categoriaTexto?: string; precioCompra: number; precioVenta: number; stock: number; estado: string }
type Paquete = { id: number; codigo: string; estado: string; nombreNegocioTemporal?: string; empresaNombre?: string; notas?: string; lineas: Linea[] }

/** API simulada en memoria: ninguna llamada sale a la red. */
async function apiSimulada(page: Page, inicial: Paquete[]) {
  const paquetes = inicial
  let siguiente = 100
  const resumen = (p: Paquete) => ({ ...p, totalLineas: p.lineas.length, lineas: undefined })
  const ok = (data: unknown, status = 200) => ({ status, contentType: 'application/json', body: JSON.stringify({ success: true, data }) })
  await page.route('**/api/**', async (route) => {
    const req = route.request()
    const url = new URL(req.url())
    const ruta = url.pathname.replace(/^.*\/api/, '')
    const metodo = req.method()
    let m: RegExpMatchArray | null
    if (ruta === '/inventario/paquetes' && metodo === 'GET') return route.fulfill(ok(paquetes.map(resumen)))
    if (ruta === '/inventario/paquetes' && metodo === 'POST') {
      const cuerpo = req.postDataJSON() as { nombreNegocioTemporal?: string; empresaId?: number; notas?: string }
      if (!cuerpo.nombreNegocioTemporal && !cuerpo.empresaId) return route.fulfill({ status: 400, contentType: 'application/json', body: JSON.stringify({ success: false, message: 'Indicá empresaId o nombreNegocioTemporal' }) })
      const nuevo: Paquete = { id: ++siguiente, codigo: `PKG-NUEVO${siguiente}`, estado: 'ABIERTO', nombreNegocioTemporal: cuerpo.nombreNegocioTemporal, notas: cuerpo.notas, lineas: [] }
      paquetes.unshift(nuevo)
      return route.fulfill(ok(resumen(nuevo), 201))
    }
    if ((m = ruta.match(/^\/inventario\/paquetes\/(\d+)$/)) && metodo === 'GET') {
      const p = paquetes.find((x) => x.id === Number(m![1]))
      return p ? route.fulfill(ok({ ...p, totalLineas: p.lineas.length })) : route.fulfill({ status: 404, contentType: 'application/json', body: '{"success":false}' })
    }
    if ((m = ruta.match(/^\/inventario\/paquetes\/(\d+)\/(cerrar|reabrir)$/)) && metodo === 'POST') {
      const p = paquetes.find((x) => x.id === Number(m![1]))!
      p.estado = m[2] === 'cerrar' ? 'CERRADO' : 'ABIERTO'
      return route.fulfill(ok({ ...p, totalLineas: p.lineas.length }))
    }
    if ((m = ruta.match(/^\/inventario\/paquetes\/(\d+)\/lineas$/)) && metodo === 'POST') {
      const p = paquetes.find((x) => x.id === Number(m![1]))!
      const l = { ...(req.postDataJSON() as Omit<Linea, 'id' | 'estado'>), id: ++siguiente, estado: 'LISTO' }
      p.lineas.push(l)
      return route.fulfill(ok(l, 201))
    }
    if ((m = ruta.match(/^\/inventario\/paquetes\/(\d+)\/lineas\/(\d+)$/))) {
      const p = paquetes.find((x) => x.id === Number(m![1]))!
      if (metodo === 'DELETE') { p.lineas = p.lineas.filter((l) => l.id !== Number(m![2])); return route.fulfill(ok(null)) }
      if (metodo === 'PUT') {
        const l = p.lineas.find((x) => x.id === Number(m![2]))!
        Object.assign(l, req.postDataJSON())
        return route.fulfill(ok(l))
      }
    }
    return route.fulfill(ok([]))
  })
}

const INICIAL = (): Paquete[] => [
  { id: 1, codigo: 'PKG-AAAA0001', estado: 'ABIERTO', nombreNegocioTemporal: 'Tienda Sol', lineas: [
    { id: 11, nombre: 'Café molido 500 g', barcode: '7441000000011', marcaTexto: 'Marca Sol', categoriaTexto: 'Abarrotes', precioCompra: 1800, precioVenta: 2500, stock: 6, estado: 'LISTO' },
    { id: 12, nombre: 'Azúcar 1 kg', precioCompra: 900, precioVenta: 1200, stock: 4, estado: 'CONFLICTO' },
  ] },
  { id: 2, codigo: 'PKG-BBBB0002', estado: 'CERRADO', empresaNombre: 'Taller Sol', lineas: [] },
]

async function entrar(page: Page, rol = 'ADMIN', tema: 'light' | 'dark' = 'light') {
  await page.addInitScript(([sesion, t]) => {
    localStorage.setItem('hotclick-auth', JSON.stringify(sesion))
    localStorage.setItem('hotclick-ui', JSON.stringify({ state: { theme: t }, version: 0 }))
    localStorage.setItem('hc-mm-v1-off', '1')
    localStorage.setItem('hc-admin-tour-v4-done', '1')
    localStorage.setItem('hotclick-cookie-consent', JSON.stringify({ analytics: false, advertising: false, functional: true, timestamp: Date.now() }))
  }, [auth(rol), tema] as const)
}

test.describe('Paquetes de inventario (consola de plataforma)', () => {
  test('lista, crea, edita líneas, cierra y reabre con el stock calculado', async ({ page }) => {
    await apiSimulada(page, INICIAL())
    await entrar(page)
    await page.setViewportSize({ width: 1440, height: 900 })
    await page.goto('/plataforma/paquetes', { waitUntil: 'domcontentloaded' })

    await expect(page.getByRole('heading', { name: 'Paquetes de inventario', level: 1 })).toBeVisible()
    await expect(page.getByRole('link', { name: /^Paquetes de inventario/ })).toBeVisible()
    await expect(page.getByRole('rowheader', { name: 'PKG-AAAA0001' })).toBeVisible()

    // Filtro por estado.
    await page.getByRole('tab', { name: 'Cerrados' }).click()
    await expect(page.getByRole('rowheader', { name: 'PKG-AAAA0001' })).toHaveCount(0)
    await expect(page.getByRole('rowheader', { name: 'PKG-BBBB0002' })).toBeVisible()
    await page.getByRole('tab', { name: 'Todos' }).click()

    // Detalle: stock = 6 + 4.
    await page.getByRole('button', { name: 'Ver el paquete PKG-AAAA0001' }).click()
    const detalle = page.getByRole('dialog', { name: 'Paquete PKG-AAAA0001' })
    await expect(detalle).toBeVisible()
    await expect(detalle.getByText('Stock total').locator('..').getByText('10', { exact: true })).toBeVisible()
    await expect(detalle.getByText('1 en conflicto')).toBeVisible()

    // Agregar una línea: valida y guarda.
    await detalle.getByRole('button', { name: 'Agregar línea' }).click()
    await detalle.getByRole('button', { name: 'Guardar línea' }).click()
    await expect(detalle.getByRole('alert')).toHaveText('El nombre es obligatorio.')
    await detalle.getByLabel('Nombre del producto').fill('Arroz 2 kg')
    await detalle.getByLabel('Precio de compra').fill('1500')
    await detalle.getByLabel('Precio de venta').fill('2100')
    await detalle.getByLabel('Stock', { exact: true }).fill('5')
    await detalle.getByRole('button', { name: 'Guardar línea' }).click()
    await expect(detalle.getByText('Arroz 2 kg')).toBeVisible()
    await expect(detalle.getByText('Stock total').locator('..').getByText('15', { exact: true })).toBeVisible()

    // Editar: el foco va al formulario y el PUT conserva marca y categoría, que el servidor borraría si faltan.
    await detalle.getByRole('button', { name: 'Editar Café molido 500 g' }).click()
    await expect(detalle.getByLabel('Nombre del producto')).toBeFocused()
    await detalle.getByLabel('Precio de venta').fill('2600')
    const put = page.waitForRequest((r) => r.method() === 'PUT' && r.url().endsWith('/inventario/paquetes/1/lineas/11'))
    await detalle.getByRole('button', { name: 'Guardar línea' }).click()
    expect((await put).postDataJSON()).toMatchObject({ precioVenta: 2600, marcaTexto: 'Marca Sol', categoriaTexto: 'Abarrotes' })

    await detalle.getByRole('button', { name: 'Editar Arroz 2 kg' }).click()
    await detalle.getByLabel('Stock', { exact: true }).fill('9')
    await detalle.getByRole('button', { name: 'Guardar línea' }).click()
    await expect(detalle.getByText('Stock total').locator('..').getByText('19', { exact: true })).toBeVisible()

    // Quitar pide confirmación; cancelar no borra nada.
    await detalle.getByRole('button', { name: 'Quitar Azúcar 1 kg' }).click()
    await detalle.getByRole('button', { name: 'Cancelar' }).click()
    await expect(detalle.getByText('Azúcar 1 kg')).toBeVisible()
    await detalle.getByRole('button', { name: 'Quitar Azúcar 1 kg' }).click()
    await detalle.getByRole('button', { name: 'Sí, quitar' }).click()
    await expect(detalle.getByText('Azúcar 1 kg')).toHaveCount(0)

    // Cerrar: ya no se editan líneas; reabrir las devuelve.
    await detalle.getByRole('button', { name: 'Cerrar paquete' }).click()
    await expect(detalle.getByRole('button', { name: 'Reabrir paquete' })).toBeVisible()
    await expect(detalle.getByRole('button', { name: 'Agregar línea' })).toHaveCount(0)
    await detalle.getByRole('button', { name: 'Reabrir paquete' }).click()
    await expect(detalle.getByRole('button', { name: 'Agregar línea' })).toBeVisible()

    // Esc cierra el panel y devuelve el foco al botón.
    await page.keyboard.press('Escape')
    await expect(detalle).toHaveCount(0)
    await expect(page.getByRole('button', { name: 'Ver el paquete PKG-AAAA0001' })).toBeFocused()
  })

  test('crear un paquete exige negocio o nombre temporal', async ({ page }) => {
    await apiSimulada(page, INICIAL())
    await entrar(page)
    await page.goto('/plataforma/paquetes', { waitUntil: 'domcontentloaded' })
    await page.getByRole('button', { name: 'Nuevo paquete' }).first().click()
    const panel = page.getByRole('dialog', { name: 'Nuevo paquete' })
    await panel.getByRole('button', { name: 'Crear paquete' }).click()
    await expect(panel.getByRole('alert')).toHaveText('Escribí el número del negocio o un nombre temporal.')
    await panel.getByLabel('Nombre temporal del negocio').fill('Pulpería Luna')
    await panel.getByRole('button', { name: 'Crear paquete' }).click()
    await expect(page.getByRole('dialog', { name: /^Paquete PKG-NUEVO/ })).toBeVisible()
  })

  for (const [ancho, alto, tema] of [[390, 844, 'light'], [390, 844, 'dark'], [1440, 900, 'light'], [1440, 900, 'dark']] as const) {
    test(`sin desborde horizontal y con foco visible a ${ancho} px, tema ${tema}`, async ({ page }) => {
      await apiSimulada(page, INICIAL())
      await entrar(page, 'ADMIN', tema)
      await page.setViewportSize({ width: ancho, height: alto })
      // Sin animación de entrada: si no, el panel se mide a mitad de camino.
      await page.emulateMedia({ reducedMotion: 'reduce' })
      await page.goto('/plataforma/paquetes', { waitUntil: 'domcontentloaded' })
      await expect(page.getByRole('heading', { name: 'Paquetes de inventario', level: 1 })).toBeVisible()
      const desborde = () => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
      const ver = page.getByRole('button', { name: 'Ver el paquete PKG-AAAA0001' })
      await expect(ver).toBeVisible()
      expect(await desborde()).toBeLessThanOrEqual(1)
      const cajaVer = await ver.boundingBox()
      expect(cajaVer!.x + cajaVer!.width).toBeLessThanOrEqual(ancho)
      await page.screenshot({ path: test.info().outputPath(`lista-${ancho}-${tema}.png`) })
      await ver.click()
      const detalle = page.getByRole('dialog', { name: 'Paquete PKG-AAAA0001' })
      await expect(detalle).toBeVisible()
      expect(await desborde()).toBeLessThanOrEqual(1)
      const caja = await detalle.boundingBox()
      expect(caja!.x).toBeGreaterThanOrEqual(-1)
      expect(caja!.x + caja!.width).toBeLessThanOrEqual(ancho + 1)
      // Objetivos táctiles de al menos 44 px en los botones de la fila de líneas.
      const alto44 = await detalle.getByRole('button', { name: 'Editar Café molido 500 g' }).boundingBox()
      expect(alto44!.height).toBeGreaterThanOrEqual(44)
      await page.screenshot({ path: test.info().outputPath(`paquetes-${ancho}-${tema}.png`) })
    })
  }

  test('un vendedor no entra a la consola de plataforma', async ({ page }) => {
    await apiSimulada(page, INICIAL())
    await entrar(page, 'EMPRENDEDOR')
    await page.goto('/plataforma/paquetes', { waitUntil: 'domcontentloaded' })
    await expect(page.getByRole('heading', { name: 'Paquetes de inventario', level: 1 })).toHaveCount(0)
    await expect(page).not.toHaveURL(/\/plataforma\/paquetes/)
  })
})
