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
  ])('%s carga %s con lazyConTextos()', (archivo, modulo) => {
    const fuente = leer(archivo)
    expect(fuente).not.toContain(`from '${modulo}'`)
    expect(fuente).toContain(`lazyConTextos(() => import('${modulo}'))`)
  })

  it('el asistente y el buscador bajan al usarlos y Sentry solo con DSN', () => {
    expect(leer('app/AppChrome.tsx')).not.toContain("from '@/components/ai/ChatModal'")
    expect(leer('app/AppChrome.tsx')).toContain("import('@/components/ai/ChatModal')")
    expect(leer('layouts/MainLayout.tsx')).not.toMatch(/from '@\/components\/ui\/SearchPanel'/)
    for (const archivo of ['main.tsx', 'store/authStore.ts', 'app/AdminErrorBoundary.tsx', 'components/comprador/estados/ErrorBoundaryComprador.tsx', 'utils/sentryDiferido.ts']) {
      expect(leer(archivo), archivo).not.toMatch(/from '(@sentry\/react|@\/utils\/sentryClient)'/)
    }
  })

  it('el motor de framer-motion no entra al arranque por los avisos ni por el banner de cookies', () => {
    for (const archivo of ['components/ui/Toast.tsx', 'components/ui/CookieBanner.tsx', 'components/ui/cookies/BarraCookies.tsx', 'layouts/MainLayout.tsx']) {
      expect(leer(archivo), archivo).not.toMatch(/from 'framer-motion'/)
    }
  })

  it('posthog-js no se importa estático en main ni en utils/posthog', () => {
    expect(leer('main.tsx')).not.toMatch(/from '(posthog-js|@posthog\/react)'/)
    expect(leer('utils/posthog.ts')).not.toMatch(/^import posthog from 'posthog-js'/m)
    expect(leer('utils/posthog.ts')).toContain("import('posthog-js')")
  })
})
