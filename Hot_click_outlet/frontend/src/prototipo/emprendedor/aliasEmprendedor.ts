import { rutaTiendaConPestana } from '@/features/aparienciaTienda/tiendaPestanas'
import { rutaCuentaConPestana } from '@/features/cuentaPlan/cuentaPlanPestanas'
import { RUTA_EMPRENDEDOR } from '@/utils/planPaths'

/**
 * ALTO-02: alias legacy `{base}/x` → `{base}/opciones/x`. Destinos ABSOLUTOS: un `<Navigate>` relativo en
 * react-router 7 se resuelve contra la ruta actual (`/emprendedor/plan/opciones/plan`, página vacía).
 */
const ALIAS = [
  'bodegas', 'bodegas/nueva', 'negocio', 'plan', 'plan/actualizado', 'ayuda',
  'consultas', 'perfil', 'cobro', 'cobro/nuevo', 'telegram', 'equipo',
] as const

/** `cobro` y `plan` ya no son pantallas: son pestañas de «Mi dinero y plan» (`/dinero-y-plan?tab=`). */
const A_CUENTA: Readonly<Record<string, string>> = {
  cobro: rutaCuentaConPestana(RUTA_EMPRENDEDOR, 'cobro'),
  plan: rutaCuentaConPestana(RUTA_EMPRENDEDOR, 'plan'),
}

/** `negocio` y `perfil` ya no son pantallas: viven como pestañas de «Tienda» (`/apariencia?tab=`). */
const A_TIENDA: Readonly<Record<string, string>> = {
  negocio: rutaTiendaConPestana(RUTA_EMPRENDEDOR, 'negocio'),
  perfil: rutaTiendaConPestana(RUTA_EMPRENDEDOR, 'perfil'),
}

export const ALIAS_EMPRENDEDOR: ReadonlyArray<{ path: string; destino: string }> = ALIAS.map((path) => ({
  path,
  destino: A_TIENDA[path] ?? A_CUENTA[path] ?? `${RUTA_EMPRENDEDOR}/opciones/${path}`,
}))
