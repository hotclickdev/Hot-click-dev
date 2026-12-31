import { ROLES_POS, ROLES_VENDEDOR } from './sistemaUser'

/**
 * Prefijos CLAUDECLICK por rol. Fuente de gates, redirects y links Figma.
 */

export const VISITANTE_BASE = '/visitante'
export const RUTA_EMPRENDEDOR = '/emprendedor'
export const RUTA_PYME = '/pyme'
export const RUTA_NEGOCIO_PLUS = '/negocio-plus'
export const ADMIN_BASE = '/admin'

const PREFIJOS_VENDEDOR = [RUTA_EMPRENDEDOR, RUTA_PYME, RUTA_NEGOCIO_PLUS] as const

export function prefijoPorPlan(planNombre: string | null | undefined): string {
  const plan = (planNombre ?? '').toUpperCase()
  if (plan === 'PYME') return RUTA_PYME
  if (plan === 'NEGOCIO_PLUS') return RUTA_NEGOCIO_PLUS
  return RUTA_EMPRENDEDOR
}

export function esPrefijoVendedor(pathname: string): boolean {
  return PREFIJOS_VENDEDOR.some((prefijo) => pathname === prefijo || pathname.startsWith(`${prefijo}/`))
}

export function restoTrasPrefijo(pathname: string, prefijo: string): string {
  if (pathname === prefijo || pathname === `${prefijo}/`) return ''
  if (pathname.startsWith(`${prefijo}/`)) return pathname.slice(prefijo.length + 1)
  return ''
}

export function rutaConPrefijo(prefijo: string, resto = '', search = ''): string {
  const path = resto ? `${prefijo}/${resto.replace(/^\//, '')}` : prefijo
  return `${path}${search}`
}

export function rutaPanelPorRol(rol: string | null | undefined, planNombre?: string | null): string {
  if (rol === 'ADMIN') return ADMIN_BASE
  if (ROLES_VENDEDOR.has(rol ?? '')) return prefijoPorPlan(planNombre)
  if (ROLES_POS.has(rol ?? '')) return '/caja'
  return '/'
}

/** El vendedor no se queda en `/admin`: todo se remapea a su prefijo. */
export function vendedorSeQuedaEnAdmin(_pathname: string): boolean {
  return false
}

export function rutaSellerDesdeAdmin(
  pathname: string,
  search: string,
  planNombre: string | null | undefined,
): string {
  const rest = pathname.replace(/^\/admin\/?/, '')
  const mapped = mapearSegmentoAdmin(rest, search, planNombre)
  const dest = rutaConPrefijo(prefijoPorPlan(planNombre), mapped)
  if (!search || (rest.startsWith('configuracion') && search.includes('seccion='))) return dest
  return `${dest}${search}`
}

/**
 * Cuenta / settings: Emp anida bajo `opciones/*`; PYME y Plus usan paths planos.
 *
 * Contrato estable (audit P2-07, ver docs/visual-ux-audit/anexo-6-propuestas.md):
 * la asimetría es intencional, no una inconsistencia a corregir de paso.
 * NO unificar sin actualizar `planPaths.test.ts` y los specs Playwright que
 * dependen de `opciones/*` (tests/emprendedor-wizard.spec.ts).
 */
export function rutaCuentaSeller(
  planNombre: string | null | undefined,
  segmento: string,
): string {
  const limpio = segmento.replace(/^\//, '').replace(/\/$/, '')
  if (prefijoPorPlan(planNombre) === RUTA_EMPRENDEDOR) {
    return limpio ? `opciones/${limpio}` : 'opciones'
  }
  return limpio
}

function mapearSegmentoAdmin(
  rest: string,
  search: string,
  planNombre: string | null | undefined,
): string {
  const limpio = rest.replace(/\/$/, '')
  if (!limpio || limpio === 'dashboard') return ''
  if (limpio === 'nuevo-producto') return 'productos/nuevo'
  if (limpio.startsWith('productos') || limpio.startsWith('pedidos')) return limpio
  if (limpio.startsWith('reportes')) return 'reportes'
  if (limpio.startsWith('configuracion')) return mapearConfiguracion(search, planNombre)
  if (limpio === 'mi-empresa') return rutaCuentaSeller(planNombre, 'negocio')
  if (limpio.startsWith('billing')) return rutaCuentaSeller(planNombre, 'plan')
  if (limpio.startsWith('copilot')) return rutaCuentaSeller(planNombre, 'consultas')
  if (limpio.startsWith('ayuda') || limpio.startsWith('garantias')) {
    return rutaCuentaSeller(planNombre, 'ayuda')
  }
  if (limpio.startsWith('bodegas')) {
    const resto = limpio === 'bodegas' ? 'bodegas' : limpio
    return rutaCuentaSeller(planNombre, resto)
  }
  if (limpio === 'equipo' || limpio.startsWith('equipo/')) {
    return rutaCuentaSeller(planNombre, 'equipo')
  }
  if (limpio === 'marcas') return rutaCuentaSeller(planNombre, '')
  if (limpio === 'ventas' || limpio.startsWith('ventas/')) return 'pedidos'
  if (limpio === 'finanzas' || limpio.startsWith('finanzas/')) return 'reportes'
  if (limpio === 'categorias' || limpio.startsWith('categorias/') || limpio === 'ofertas' || limpio.startsWith('ofertas/')) return 'productos'
  if (
    limpio === 'clientes' || limpio.startsWith('clientes/') ||
    limpio === 'compras' || limpio.startsWith('compras/') ||
    limpio === 'proveedores' || limpio.startsWith('proveedores/') ||
    limpio === 'blog' || limpio.startsWith('blog/')
  ) return ''
  return limpio
}

function mapearConfiguracion(search: string, planNombre: string | null | undefined): string {
  if (search.includes('seccion=marca')) return rutaCuentaSeller(planNombre, 'negocio')
  if (search.includes('seccion=bodega')) return rutaCuentaSeller(planNombre, 'bodegas')
  return rutaCuentaSeller(planNombre, '')
}

const MAPA_PROTOTIPO: ReadonlyArray<readonly [string, string]> = [
  ['/prototipo/visitante', VISITANTE_BASE],
  ['/prototipo/emprendedor', RUTA_EMPRENDEDOR],
  ['/prototipo/pyme', RUTA_PYME],
  ['/prototipo/negocio-plus', RUTA_NEGOCIO_PLUS],
  ['/prototipo/admin', ADMIN_BASE],
]

export function destinoPrototipo(pathname: string, search = ''): string {
  if (pathname === '/prototipo' || pathname === '/prototipo/') return `${VISITANTE_BASE}${search}`
  for (const [desde, hacia] of MAPA_PROTOTIPO) {
    if (pathname === desde) return `${hacia}${search}`
    if (pathname.startsWith(`${desde}/`)) return `${hacia}${pathname.slice(desde.length)}${search}`
  }
  return `${VISITANTE_BASE}${search}`
}
