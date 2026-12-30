import { chromium } from '@playwright/test'

/**
 * La primera visita a un Vite recién levantado compila dependencias y recarga la página: el primer `goto` de una
 * prueba podía quedarse esperando. Se visita cada servidor una vez antes de las pruebas. Las llamadas a /api se
 * cortan aquí (el proxy de Vite apunta a un backend que estas pruebas no usan).
 */
export default async function calentar() {
  const urls = (process.env.FIDELIDAD_URLS ?? '').split(',').filter(Boolean)
  const navegador = await chromium.launch(process.env.CI ? {} : { channel: 'chrome' })
  try {
    for (const url of urls) {
      const pagina = await navegador.newPage()
      await pagina.route('**/api/**', (route) => route.abort())
      // Vite puede cortar la primera carga (ERR_ABORTED) al recargar tras optimizar dependencias: se reintenta.
      for (let vuelta = 0; vuelta < 3; vuelta++) {
        await pagina.goto(url, { waitUntil: 'domcontentloaded', timeout: 150_000 }).catch(() => undefined)
        await pagina.waitForFunction(() => (document.getElementById('root')?.childElementCount ?? 0) > 0, undefined, { timeout: 150_000 })
          .catch(() => undefined)
      }
      await pagina.close()
    }
  } finally {
    await navegador.close()
  }
}
