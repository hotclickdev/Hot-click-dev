import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { createRoutesFromElements, matchPath, matchRoutes } from 'react-router-dom'
import { rutaSeller } from '@/prototipo/compartido/plan'
import { rutasVendedor } from '@/prototipo/compartido/SellerRoutes'
import { rutaSellerDesdeAdmin } from '@/utils/planPaths'

const leer = (ruta: string) => readFileSync(new URL(ruta, import.meta.url), 'utf8')

/** `path="..."` de un archivo de rutas, sin el comodín `*` (que existe para que la ruta mala caiga en el 404). */
function patronesDeclarados(fuente: string, soloAbsolutos: boolean): string[] {
  const todos = [...fuente.matchAll(/<Route\s+path="([^"]+)"/g)].map((m) => m[1] ?? '')
  return todos.filter((p) => p !== '*' && (!soloAbsolutos || p.startsWith('/')))
}

const RAIZ = patronesDeclarados(leer('./AppRoutes.tsx'), true)
const EMPRENDEDOR = patronesDeclarados(leer('../prototipo/emprendedor/EmprendedorRoutes.tsx'), false)

const coincide = (patrones: string[], pathname: string) =>
  patrones.some((patron) => matchPath({ path: patron, end: true }, pathname) !== null)

/** Hoja de PYME / Negocio Plus: una ruta concreta (o el índice), nunca el comodín `*` del 404 del panel. */
function existeEnPanelVendedor(base: string, resto: string): boolean {
  const arbol = createRoutesFromElements(rutasVendedor((segmento = '') => rutaSeller(base, segmento)))
  const hoja = matchRoutes(arbol, `/${resto}`.replace(/\/$/, '') || '/')?.at(-1)?.route
  return hoja !== undefined && hoja.path !== '*'
}

/** ¿La URL del atajo termina en una pantalla que existe, para todo vendedor y no solo en el árbol raíz? */
function atajoLlegaAPantalla(url: string): boolean {
  const { pathname, search } = new URL(url, 'https://hotclick.lat')
  if (!coincide(RAIZ, pathname)) return false
  if (!pathname.startsWith('/admin/')) return true
  // `/admin/*` reparte por rol: el vendedor cae en su plan; ahí no puede terminar en el 404 del panel.
  return (['EMPRENDEDOR', 'PYME', 'NEGOCIO_PLUS'] as const).every((plan) => {
    const destino = new URL(rutaSellerDesdeAdmin(pathname, search, plan), 'https://hotclick.lat')
    const [, base, ...resto] = destino.pathname.split('/')
    if (plan === 'EMPRENDEDOR') return resto.length === 0 || coincide(EMPRENDEDOR, `/${resto.join('/')}`)
    return existeEnPanelVendedor(`/${base}`, resto.join('/'))
  })
}

const urlsDelManifiesto: string[] = (JSON.parse(leer('../../public/manifest.webmanifest')) as { shortcuts: { url: string }[] })
  .shortcuts.map((s) => s.url)

const urlsDeVite = [...(/shortcuts:\s*\[([\s\S]*?)\n\s{8}\],/.exec(leer('../../vite.config.ts'))?.[1] ?? '').matchAll(/url:\s*'([^']+)'/g)]
  .map((m) => m[1] ?? '')

describe('atajos de la app instalada (PWA) (P1-2)', () => {
  it('hay atajos y el manifiesto público y vite.config.ts dicen lo mismo', () => {
    expect(urlsDelManifiesto.length).toBeGreaterThan(0)
    expect(urlsDeVite).toEqual(urlsDelManifiesto)
  })

  it.each(urlsDelManifiesto)('el atajo %s apunta a una pantalla que existe', (url) => {
    expect(atajoLlegaAPantalla(url), url).toBe(true)
  })

  it('la comprobación detecta los atajos viejos de inventario (rutas que ya no existen)', () => {
    expect(atajoLlegaAPantalla('/admin/inventario/captura?modo=captura')).toBe(false)
    expect(atajoLlegaAPantalla('/admin/inventario/paquetes')).toBe(false)
    expect(atajoLlegaAPantalla('/pos/caja')).toBe(false)
  })

  it('no quedan atajos de inventario', () => {
    expect(urlsDelManifiesto.some((u) => u.includes('/inventario'))).toBe(false)
  })
})
