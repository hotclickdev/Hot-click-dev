import { SEGMENTO_DINERO_Y_PLAN } from '@/utils/capacidades'

/**
 * Pestañas de la pantalla «Mi dinero y plan» (`/dinero-y-plan` en cada panel). El orden es el que se ve.
 * Cada dato vive en una sola pestaña: cuentas de cobro, factura quincenal a HotClick, facturas que piden los
 * compradores y el plan (ver, comparar y cambiar).
 */
export const PESTANAS_CUENTA = ['cobro', 'factura', 'pedidos', 'plan'] as const
export type PestanaCuenta = (typeof PESTANAS_CUENTA)[number]

type Disponibles = Readonly<{
  /** Capacidad `dinero`: cobros y facturas (las mismas que ya exigía «Mi dinero»). */
  dinero: boolean
  /** Capacidad `plan`: ver y cambiar el plan (la misma que ya exigía «Tu plan»). */
  plan: boolean
}>

export function pestanasDisponibles(d: Disponibles): PestanaCuenta[] {
  return PESTANAS_CUENTA.filter((p) => (p === 'plan' ? d.plan : d.dinero))
}

/** La pestaña del enlace (`?tab=`) si está disponible; si no, la primera. */
export function pestanaInicial(param: string | null, disponibles: readonly PestanaCuenta[]): PestanaCuenta {
  return disponibles.find((p) => p === param) ?? disponibles[0] ?? 'cobro'
}

/** Destino de las rutas viejas (`/cobro`, `/plan`…) dentro de «Mi dinero y plan». `extra` conserva otros parámetros (p. ej. `plan=PYME`). */
export function rutaCuentaConPestana(base: string, pestana: PestanaCuenta, extra?: URLSearchParams): string {
  const q = new URLSearchParams(extra)
  q.set('tab', pestana)
  return `${base.replace(/\/+$/, '')}/${SEGMENTO_DINERO_Y_PLAN}?${q.toString()}`
}

/**
 * Pestaña a la que lleva una ruta vieja: `cobro` abre «Métodos de cobro» (o la factura si el enlace traía `?tab=factura|pedidos`)
 * y `plan` abre «Plan».
 */
export function pestanaDeRutaVieja(origen: 'cobro' | 'plan', search: URLSearchParams): PestanaCuenta {
  if (origen === 'plan') return 'plan'
  const t = search.get('tab')
  return t === 'factura' || t === 'pedidos' ? t : 'cobro'
}
