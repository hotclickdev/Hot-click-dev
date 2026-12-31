import useAuthStore from '@/store/authStore'

/**
 * Modelo Dueño + Empleado. El servidor (CapacidadesEquipo) manda en el login qué partes del panel puede usar cada
 * miembro; la UI arma el menú por capacidad, no por nombre de rol. Las reglas reales siguen en el servidor: esto
 * solo evita mostrar pantallas que darían 403.
 */
export type Capacidad =
  | 'pos' | 'pedidos' | 'productos' | 'stock' | 'clientes' | 'editar' | 'visibilidad'
  | 'panel' | 'reportes.costos' | 'plan' | 'dinero' | 'fiscal' | 'equipo' | 'sucursales'
  | 'publicidad' | 'importar' | 'ia' | 'borrar-datos'

/**
 * Primer segmento de ruta del panel PyME / Plus → capacidad que exige. Lo que no está aquí lo ven todos
 * (inicio, opciones, perfil, notificaciones, ayuda, consultas, carrito…).
 */
export const CAPACIDAD_POR_SEGMENTO: Readonly<Record<string, Capacidad>> = {
  pos: 'pos',
  pedidos: 'pedidos',
  recoleccion: 'pedidos',
  encargos: 'pedidos',
  productos: 'productos',
  etiquetas: 'productos',
  contenido: 'productos',
  bodegas: 'stock',
  tienda: 'visibilidad',
  // El servidor exige ser dueño (el ADMIN de equipo recibiría 403): capacidad solo del dueño.
  apariencia: 'panel',
  reportes: 'reportes.costos',
  cobro: 'dinero',
  negocio: 'fiscal',
  plan: 'plan',
  equipo: 'equipo',
  sucursales: 'sucursales',
  // Vincular Telegram es del dueño en el servidor (403 al EDITOR, matriz QA B-2b).
  telegram: 'panel',
  // Armar la tienda es del dueño: un miembro del equipo no configura el negocio desde cero.
  'negocio-rapido': 'panel',
}

/** Segmentos que ve todo el equipo a propósito (ninguno pide capacidad en `CAPACIDAD_POR_SEGMENTO`). */
export const SEGMENTOS_PARA_TODOS: readonly string[] = [
  '', 'opciones', 'perfil', 'notificaciones', 'ayuda', 'consultas', 'carrito', 'compra-ok',
  'proximamente',
]

/** Sin `capacidades` (dueño antiguo sin membresía o sesión anterior a este cambio) no se recorta nada. */
export function puede(capacidades: readonly string[] | null | undefined, cap: Capacidad): boolean {
  if (capacidades == null) return true
  return capacidades.includes(cap)
}

/** Segmento de una ruta relativa al panel (`'pos'`, `'cobro/nuevo'` → `'cobro'`, `''` → `''`). */
export function primerSegmento(segmento: string): string {
  return segmento.replace(/^\/+/, '').split(/[/?#]/)[0] ?? ''
}

/**
 * Pantalla única «Mi dinero y plan»: junta `cobro` (capacidad `dinero`) y `plan` (capacidad `plan`). No crea permisos
 * nuevos: entra quien tenga cualquiera de las dos y cada pestaña sigue exigiendo la suya.
 */
export const SEGMENTO_DINERO_Y_PLAN = 'dinero-y-plan'

export function puedeSegmento(capacidades: readonly string[] | null | undefined, segmento: string): boolean {
  const seg = primerSegmento(segmento)
  if (seg === SEGMENTO_DINERO_Y_PLAN) return puede(capacidades, 'dinero') || puede(capacidades, 'plan')
  const cap = CAPACIDAD_POR_SEGMENTO[seg]
  return cap === undefined || puede(capacidades, cap)
}

/** Segmento de `pathname` bajo `basePath` del panel (`/pyme/cobro/nuevo` con base `/pyme` → `cobro`). */
export function segmentoBajoBase(pathname: string, basePath: string): string {
  const base = basePath.replace(/\/+$/, '')
  if (base && pathname !== base && !pathname.startsWith(`${base}/`)) return ''
  return primerSegmento(pathname.slice(base.length))
}

export function usePuede(cap: Capacidad): boolean {
  const capacidades = useAuthStore((s) => s.capacidades)
  return puede(capacidades, cap)
}

export function usePuedeSegmento(): (segmento: string) => boolean {
  const capacidades = useAuthStore((s) => s.capacidades)
  return (segmento: string) => puedeSegmento(capacidades, segmento)
}
