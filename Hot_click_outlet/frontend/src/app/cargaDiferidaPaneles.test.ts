import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'

const src = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const leer = (ruta: string) => readFileSync(resolve(src, ruta), 'utf8')

/** QA 30-nov, M4: paneles, caja, asistente y PostHog no van en el JS inicial del marketplace. */
describe('carga diferida de piezas pesadas', () => {
  it.each([
    ['app/AdminRoleSwitch.tsx', '@/layouts/AdminLayout'],
    ['app/PlataformaAcceso.tsx', '@/pages/plataforma/PlataformaShell'],
    ['app/CajaShell.tsx', '@/layouts/POSShell'],
    ['app/AppChrome.tsx', '@/components/ai/ChatModal'],
  ])('%s carga %s con lazy()', (archivo, modulo) => {
    const fuente = leer(archivo)
    expect(fuente).not.toContain(`from '${modulo}'`)
    expect(fuente).toContain(`lazy(() => import('${modulo}'))`)
  })

  it('posthog-js no se importa estático en main ni en utils/posthog', () => {
    expect(leer('main.tsx')).not.toMatch(/from '(posthog-js|@posthog\/react)'/)
    expect(leer('utils/posthog.ts')).not.toMatch(/^import posthog from 'posthog-js'/m)
    expect(leer('utils/posthog.ts')).toContain("import('posthog-js')")
  })
})
