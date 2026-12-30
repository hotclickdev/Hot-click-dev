import { ocasionesActivas } from '@/config/featureFlags'

export type ItemMenu = {
  icono: string
  clave: string
  to: string
  exact?: boolean
  badge?: 'moderacion' | 'dinero' | 'operacion'
  /** Entrada detrás de un interruptor VITE_FF_*: solo se muestra si la función está encendida. */
  flag?: 'paquetes'
}

/*
 * Riel de la consola agrupado por secciones, como el prototipo aprobado. Mismas rutas de antes.
 * S-045: `id` y `clave` apuntan a panelPlataforma.grupos.* y panelPlataforma.menu.* (es, en, pt).
 */
export const GRUPOS: ReadonlyArray<{ id: string; items: ReadonlyArray<ItemMenu> }> = [
  {
    id: 'operacion',
    items: [
      { icono: 'inicio', clave: 'inicio', to: '/plataforma', exact: true },
      { icono: 'moderacion', clave: 'revisar', to: '/plataforma/moderacion', badge: 'moderacion' },
      { icono: 'pedidos', clave: 'pedidos', to: '/plataforma/pedidos' },
      { icono: 'campo', clave: 'campo', to: '/plataforma/operacion', badge: 'operacion' },
      { icono: 'campo', clave: 'rutas', to: '/plataforma/rutas' },
      { icono: 'paquetes', clave: 'paquetes', to: '/plataforma/paquetes', flag: 'paquetes' },
    ],
  },
  {
    id: 'negocios',
    items: [
      { icono: 'negocios', clave: 'tiendas', to: '/plataforma/negocios' },
      { icono: 'crm', clave: 'crm', to: '/plataforma/crm' },
      // Solo con VITE_FF_OCASIONES: etiquetas de ocasión por producto (ADMIN).
      ...(ocasionesActivas() ? [{ icono: 'negocios', clave: 'ocasiones', to: '/plataforma/ocasiones' }] : []),
    ],
  },
  {
    id: 'dinero',
    items: [
      { icono: 'dinero', clave: 'quincena', to: '/plataforma/dinero', badge: 'dinero' },
      { icono: 'facturas', clave: 'facturas', to: '/plataforma/facturas-negocios' },
    ],
  },
  {
    id: 'fiscal',
    items: [
      { icono: 'contador', clave: 'contador', to: '/plataforma/contador' },
      { icono: 'reglas', clave: 'reglas', to: '/plataforma/reglas' },
    ],
  },
  {
    id: 'ajustes',
    items: [
      { icono: 'control', clave: 'control', to: '/plataforma/control' },
      { icono: 'seguridad', clave: 'acceso', to: '/plataforma/seguridad' },
      { icono: 'ia', clave: 'ia', to: '/plataforma/ia' },
    ],
  },
]

export const TODOS = GRUPOS.flatMap((grupo) => grupo.items)

/** Quita las entradas cuyo interruptor está apagado. Con todos apagados queda el menú de siempre. */
export function itemsVisibles<T extends ItemMenu>(items: ReadonlyArray<T>, encendidos: { paquetes: boolean }): T[] {
  return items.filter((item) => !item.flag || encendidos[item.flag])
}
