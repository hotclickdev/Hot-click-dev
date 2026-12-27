import { test, expect, type Page } from '@playwright/test'
import { SSE, entrarPanel } from './helpers/asesorFixtures'

/**
 * Asesor (Fase 0) con el interruptor encendido y el servidor simulado:
 * `E2E_FF_ASESOR=true pnpm exec playwright test tests/asesor.spec.ts`
 * Con `ASESOR_CAPTURAS=<carpeta>` guarda además las capturas 390 / 768 / 1440 en claro y oscuro.
 */
test.use(process.env.CI ? {} : { channel: 'chrome' })
test.skip(process.env.E2E_FF_ASESOR !== 'true', 'Necesita E2E_FF_ASESOR=true')

const cajon = (page: Page) => page.getByRole('dialog', { name: 'Asesor' })
const campo = (page: Page) => cajon(page).getByRole('textbox', { name: 'Escribí tu pregunta' })

async function preguntar(page: Page, texto: string) {
  await campo(page).fill(texto)
  await campo(page).press('Enter')
}

test.describe('PC', () => {
  test.use({ viewport: { width: 1440, height: 900 } })

  test('abre desde el menú, sigue abierto al navegar, Escape cierra y devuelve el foco', async ({ page }) => {
    const { pedidas } = await entrarPanel(page)
    const entrada = page.getByRole('group', { name: 'Negocio' }).getByRole('button', { name: 'Asesor' })
    await expect(entrada).toBeVisible()
    expect(pedidas.filter((r) => r.includes('/ai/'))).toEqual([])

    await entrada.click()
    await expect(cajon(page)).toBeVisible()
    await expect(entrada).toHaveAttribute('aria-expanded', 'true')
    await expect(campo(page)).toBeFocused()

    await page.getByRole('link', { name: 'Pedidos', exact: true }).first().click()
    await expect(page).toHaveURL(/\/pyme\/pedidos/)
    await expect(cajon(page)).toBeVisible()

    // Fuera del cajón Escape no lo cierra; dentro sí.
    await campo(page).focus()
    await page.keyboard.press('Escape')
    await expect(cajon(page)).toHaveCount(0)
  })

  test('Tab da la vuelta dentro del cajón y Escape devuelve el foco al menú', async ({ page }) => {
    await entrarPanel(page)
    const entrada = page.getByRole('button', { name: 'Asesor', exact: true })
    await entrada.click()
    await expect(campo(page)).toBeFocused()
    for (let i = 0; i < 8; i++) {
      await page.keyboard.press('Tab')
      expect(await cajon(page).evaluate((el) => el.contains(document.activeElement))).toBe(true)
    }
    await page.keyboard.press('Escape')
    await expect(entrada).toBeFocused()
  })

  test('responde con cifras, texto y botón de pantalla', async ({ page }) => {
    const { preguntas } = await entrarPanel(page)
    await page.getByRole('button', { name: 'Asesor', exact: true }).click()
    await cajon(page).getByRole('button', { name: 'Qué se agota' }).click()
    await expect(cajon(page).getByRole('log')).toContainText('Café 500 g (2), Taza azul (1) y Filtro (0).')
    expect(preguntas).toEqual(['¿Qué productos se me están agotando?'])
    await expect(cajon(page).getByRole('definition').first()).toHaveText('₡84.500')
    await cajon(page).getByRole('link', { name: 'Abrir Mis productos' }).click()
    await expect(page).toHaveURL(/\/pyme\/productos/)
    await expect(cajon(page)).toBeVisible()
  })

  test('muestra el paso mientras piensa y «Parar» corta la respuesta', async ({ page }) => {
    await entrarPanel(page)
    // `page.route` entrega el cuerpo de una vez: para ver el paso hace falta un flujo que quede abierto.
    await page.evaluate((paso) => {
      const original = globalThis.fetch
      globalThis.fetch = (url, opciones) => {
        if (!String(url).endsWith('/ai/chat')) return original(url, opciones)
        const cuerpo = new ReadableStream({
          start(c) {
            c.enqueue(new TextEncoder().encode(paso))
            opciones?.signal?.addEventListener('abort', () => c.error(new DOMException('x', 'AbortError')))
          },
        })
        return Promise.resolve(new Response(cuerpo, { status: 200 }))
      }
    }, SSE.evento('paso', { texto: 'Revisando tu inventario…' }))
    await page.getByRole('button', { name: 'Asesor', exact: true }).click()
    await preguntar(page, '¿Qué se agota?')
    await expect(page.getByTestId('asesor-pensando')).toHaveText('Revisando tu inventario…')
    await cajon(page).getByRole('button', { name: 'Parar respuesta' }).click()
    await expect(cajon(page).getByText('Paraste la respuesta.')).toBeVisible()
    await expect(cajon(page).getByRole('button', { name: 'Enviar pregunta' })).toBeVisible()
  })

  test('respuesta larga detrás de «Ver más»', async ({ page }) => {
    await entrarPanel(page, { chat: [SSE.larga] })
    await page.getByRole('button', { name: 'Asesor', exact: true }).click()
    await preguntar(page, '¿Cómo va el café?')
    const verMas = cajon(page).getByRole('button', { name: 'Ver más' })
    await expect(verMas).toBeVisible()
    await expect(cajon(page).getByRole('log')).not.toContainText('Este es el final.')
    await verMas.click()
    await expect(cajon(page).getByRole('log')).toContainText('Este es el final.')
  })

  test('rechazo por tema con sugerencias', async ({ page }) => {
    await entrarPanel(page, { chat: [SSE.tema] })
    await page.getByRole('button', { name: 'Asesor', exact: true }).click()
    await preguntar(page, '¿Quién ganó el partido?')
    await expect(cajon(page).getByRole('log')).toContainText('yo solo trabajo con HotClick')
    await expect(cajon(page).getByRole('button', { name: 'Qué se agota' })).toBeVisible()
  })

  test('dos fallos ofrecen soporte: se envía exactamente la vista previa aprobada', async ({ page }) => {
    const { tickets } = await entrarPanel(page, { chat: [SSE.error] })
    await page.getByRole('button', { name: 'Asesor', exact: true }).click()
    await preguntar(page, 'No abre mi factura')
    await expect(cajon(page).getByRole('alert')).toContainText('Tu consulta no se gastó.')
    await cajon(page).getByRole('button', { name: 'Reintentar' }).click()

    const tarjeta = cajon(page).getByRole('region', { name: /No pude resolverlo/ })
    await expect(tarjeta).toBeVisible()
    expect(tickets).toEqual([])
    await tarjeta.getByRole('button', { name: 'Editar' }).click()
    await tarjeta.getByRole('textbox').fill('No abre mi factura. Escribime a persona@example.com')
    await tarjeta.getByRole('button', { name: 'Ver vista previa' }).click()
    const previa = tarjeta.getByTestId('asesor-previa')
    await expect(previa).toContainText('[dato oculto]')
    const visto = await previa.locator('p').allInnerTexts()
    await tarjeta.getByRole('button', { name: 'Enviar a soporte' }).click()

    await expect(cajon(page).getByText('Tu caso es el #1284')).toBeVisible()
    expect(tickets).toHaveLength(1)
    expect([tickets[0].titulo, tickets[0].descripcion]).toEqual(visto)
    expect(tickets[0].titulo).toMatch(/^\[ASESOR\] /)
    expect(JSON.stringify(tickets)).not.toContain('example.com')
  })

  test('cancelar la tarjeta de soporte no envía nada', async ({ page }) => {
    const { tickets, preguntas } = await entrarPanel(page)
    await page.getByRole('button', { name: 'Asesor', exact: true }).click()
    await preguntar(page, 'Quiero hablar con una persona')
    await cajon(page).getByRole('button', { name: 'Cancelar' }).click()
    await expect(cajon(page).getByRole('region')).toHaveCount(0)
    expect(tickets).toEqual([])
    expect(preguntas).toEqual([])
  })

  test('sin cupo y sin conexión', async ({ page, context }) => {
    await entrarPanel(page)
    await page.getByRole('button', { name: 'Asesor', exact: true }).click()
    await campo(page).fill('Mi pregunta')
    await context.setOffline(true)
    await expect(cajon(page).getByText('Sin conexión. Tu pregunta sigue aquí cuando vuelva.')).toBeVisible()
    await expect(campo(page)).toHaveValue('Mi pregunta')
    await expect(cajon(page).getByRole('button', { name: 'Enviar pregunta' })).toBeDisabled()
    await context.setOffline(false)
    await expect(cajon(page).getByRole('button', { name: 'Enviar pregunta' })).toBeEnabled()
  })

  test('cuota agotada: explica y lleva a los planes', async ({ page }) => {
    await entrarPanel(page, { uso: { habilitado: true, limite: 80, llamadas: 80 } })
    await page.getByRole('button', { name: 'Asesor', exact: true }).click()
    await expect(cajon(page).getByText(/Ya usaste las consultas de este mes/)).toBeVisible()
    await expect(cajon(page).getByRole('link', { name: 'Ver planes' })).toHaveAttribute('href', '/pyme/plan')
    await expect(campo(page)).toHaveCount(0)
  })

  test('un empleado no ve la entrada', async ({ page }) => {
    await entrarPanel(page, { rolEquipo: 'EDITOR' })
    await expect(page.getByRole('navigation', { name: 'Navegación vendedor' })).toBeVisible()
    await expect(page.getByRole('button', { name: /Asesor/ })).toHaveCount(0)
  })

  test('el enlace viejo de Consultas abre el Asesor', async ({ page }) => {
    await entrarPanel(page, { ruta: '/pyme/consultas' })
    await expect(cajon(page)).toBeVisible()
    await expect(page).toHaveURL(/\/pyme$/)
  })
})

test.describe('móvil', () => {
  test.use({ viewport: { width: 390, height: 844 } })

  test('botón flotante, hoja modal sin sexto botón en la barra, y se cierra al abrir una pantalla', async ({ page }) => {
    await entrarPanel(page)
    const boton = page.getByRole('button', { name: 'Abrir el Asesor' })
    await expect(boton).toBeVisible()
    const barra = page.getByRole('navigation', { name: 'Navegación del vendedor' })
    await expect(barra.getByRole('link')).toHaveCount(5)
    const [cajaBoton, cajaBarra] = [await boton.boundingBox(), await barra.boundingBox()]
    expect(cajaBoton!.y + cajaBoton!.height).toBeLessThanOrEqual(cajaBarra!.y)

    await boton.click()
    await expect(cajon(page)).toHaveAttribute('aria-modal', 'true')
    await expect(campo(page)).not.toBeFocused()
    await page.keyboard.press('Escape')
    await expect(cajon(page)).toHaveCount(0)
    await expect(boton).toBeFocused()

    await boton.click()
    await cajon(page).getByRole('button', { name: 'Qué se agota' }).click()
    await cajon(page).getByRole('link', { name: 'Abrir Mis productos' }).click()
    await expect(cajon(page)).toHaveCount(0)
    await expect(page).toHaveURL(/\/pyme\/productos/)
  })

  test('Emprendedor también lo tiene', async ({ page }) => {
    await entrarPanel(page, { plan: 'EMPRENDEDOR', uso: { habilitado: false, limite: 0, llamadas: 0 } })
    await page.getByRole('button', { name: 'Abrir el Asesor' }).click()
    await expect(cajon(page).getByText('Tu plan todavía no incluye consultas al Asesor.')).toBeVisible()
  })
})

test('con «reducir movimiento» la respuesta aparece completa y nada se anima', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.setViewportSize({ width: 1440, height: 900 })
  await entrarPanel(page)
  await page.getByRole('button', { name: 'Asesor', exact: true }).click()
  const duracion = await cajon(page).evaluate((el) => Number.parseFloat(getComputedStyle(el).animationDuration))
  expect(duracion).toBeLessThan(0.01)
  await cajon(page).getByRole('button', { name: 'Qué se agota' }).click()
  await expect(cajon(page).getByRole('log')).toContainText('Filtro (0).')
})

const carpeta = process.env.ASESOR_CAPTURAS
test.describe('capturas', () => {
  test.skip(!carpeta, 'Solo con ASESOR_CAPTURAS')
  for (const [ancho, alto] of [[390, 844], [768, 1024], [1440, 900]]) {
    for (const oscuro of [false, true]) {
      test(`${ancho} ${oscuro ? 'oscuro' : 'claro'}`, async ({ page }) => {
        const guardar = (n: string) => page.screenshot({ path: `${carpeta}/${ancho}-${oscuro ? 'oscuro' : 'claro'}-${n}.png` })
        await page.emulateMedia({ reducedMotion: 'reduce' })
        await page.setViewportSize({ width: ancho, height: alto })
        await entrarPanel(page, { oscuro, chat: [SSE.completa, SSE.error] })
        const abrir = page.getByRole('button', { name: ancho < 768 ? 'Abrir el Asesor' : 'Asesor', exact: true })
        await expect(abrir).toBeVisible()
        await expect(page.locator('html')).toHaveClass(oscuro ? /\bdark\b/ : /\blight\b/)
        await page.waitForLoadState('networkidle')
        await guardar('0-cerrado')
        await abrir.click()
        await expect(cajon(page).getByRole('button', { name: 'Qué se agota' })).toBeVisible()
        await guardar('1-vacio')
        await cajon(page).getByRole('button', { name: 'Qué se agota' }).click()
        await expect(cajon(page).getByRole('button', { name: 'No me ayudó' })).toBeVisible()
        await guardar('2-respuesta')
        await preguntar(page, 'No logro activar la factura electrónica')
        await cajon(page).getByRole('button', { name: 'Reintentar' }).click()
        await expect(cajon(page).getByRole('region')).toBeVisible()
        await guardar('3-soporte')
      })
    }
  }
})
