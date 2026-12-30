import { matchPath } from 'react-router-dom'
import type { ItemNav } from './PrototipoSidebarNav'

/** Activo por ruta propia (`to`/`end`) o por alguna de las rutas extra (prefijo de segmento, no de texto). */
export function itemActivo(pathname: string, item: Pick<ItemNav, 'to' | 'end' | 'activoEn'>): boolean {
  if (matchPath({ path: item.to, end: item.end ?? false }, pathname)) return true
  return (item.activoEn ?? []).some((ruta) => matchPath({ path: ruta, end: false }, pathname) != null)
}
