import { test, expect } from '@playwright/test'
import { entrarPanel, type PlanPrueba } from './helpers/asesorFixtures'

/** Interruptor `VITE_FF_ASESOR` apagado (valor por defecto): no existe nada del Asesor ni sale ninguna llamada suya. */
test.use(process.env.CI ? {} : { channel: 'chrome' })
test.skip(process.env.E2E_FF_ASESOR === 'true', 'Corre con el Asesor apagado')

for (const plan of ['EMPRENDEDOR', 'PYME'] as PlanPrueba[]) {
  for (const ancho of [390, 1440]) {
    test(`${plan} a ${ancho}: sin entrada, botón, cajón ni llamadas`, async ({ page }) => {
      const modulos: string[] = []
      page.on('request', (r) => { if (/AsesorCajon/.test(r.url())) modulos.push(r.url()) })
      await page.setViewportSize({ width: ancho, height: 844 })
      const { pedidas } = await entrarPanel(page, { plan })
      await expect(page.getByRole('navigation', { name: /Navegación (del )?(vendedor|emprendedor)/ }).filter({ visible: true }).first()).toBeVisible()
      await page.waitForLoadState('networkidle')

      await expect(page.getByRole('button', { name: /Asesor/ })).toHaveCount(0)
      await expect(page.locator('.hc-asesor-panel')).toHaveCount(0)
      expect(pedidas.length).toBeGreaterThan(0)
      expect(pedidas.filter((r) => /\/ai\/|asesor|soporte/.test(r))).toEqual([])
      expect(modulos).toEqual([])
    })
  }
}
