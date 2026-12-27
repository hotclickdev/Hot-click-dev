import { rutaTiendaConPestana } from '@/features/aparienciaTienda/tiendaPestanas'
import { RUTA_EMPRENDEDOR } from '@/utils/planPaths'

/**
 * ALTO-02: alias legacy `{base}/x` → `{base}/opciones/x`. Destinos ABSOLUTOS: un `<Navigate>` relativo en
 * react-router 7 se resuelve contra la ruta actual (`/emprendedor/plan/opciones/plan`, página vacía).
 */
const ALIAS = [
  'bodegas', 'bodegas/nueva', 'negocio', 'plan', 'plan/actualizado', 'ayuda',
  'consultas', 'perfil', 'cobro', 'cobro/nuevo', 'telegram', 'equipo',
] as const

/** `negocio` y `perfil` ya no son pantallas: viven como pestañas de «Tienda» (`/apariencia?tab=`). */
const A_TIENDA: Readonly<Record<string, string>> = {
  negocio: rutaTiendaConPestana(RUTA_EMPRENDEDOR, 'negocio'),
  perfil: rutaTiendaConPestana(RUTA_EMPRENDEDOR, 'perfil'),
}

export const ALIAS_EMPRENDEDOR: ReadonlyArray<{ path: string; destino: string }> = ALIAS.map((path) => ({
  path,
  destino: A_TIENDA[path] ?? `${RUTA_EMPRENDEDOR}/opciones/${path}`,
}))
